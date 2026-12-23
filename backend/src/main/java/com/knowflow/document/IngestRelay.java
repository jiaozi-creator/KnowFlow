package com.knowflow.document;

import com.knowflow.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.TimeUnit;

/** PostgreSQL owns delivery intent. RabbitMQ is a durable wake-up channel. */
@Component
public class IngestRelay {
    private final JdbcTemplate db;
    private final RabbitTemplate broker;
    private static final Logger log=LoggerFactory.getLogger(IngestRelay.class);
    public IngestRelay(JdbcTemplate db, RabbitTemplate broker){this.db=db;this.broker=broker;}
    record Delivery(long task,long sequence) {}
    public record Claim(DocumentIngestionMessage message,long generation) {}

    @Transactional(propagation=Propagation.MANDATORY)
    public void enqueue(long task) {
        db.update("insert into kf_ingest_outbox(task_id) values(?)",task);
    }
    @Scheduled(fixedDelay=1200)
    public void publish() {
        var jobs=db.query("""
            with due as (
              select o.task_id from kf_ingest_outbox o
              join ingestion_task t on t.id=o.task_id
              where o.due_at<=now() and (o.worker_until is null or o.worker_until<=now()) and (o.retry_after is null or o.retry_after<=now())
                and t.status in ('PENDING','PARSING','CHUNKING','EMBEDDING')
              order by o.due_at limit 8 for update of o skip locked
            )
            update kf_ingest_outbox o set delivery=delivery+1,due_at=now()+interval '45 seconds'
            from due where due.task_id=o.task_id returning o.task_id,o.delivery
            """,(r,i)->new Delivery(r.getLong(1),r.getLong(2)));
        for(var job:jobs) {
            try {
                CorrelationData cd=new CorrelationData(UUID.randomUUID().toString());
                broker.convertAndSend(RabbitConfig.INGESTION_EXCHANGE,RabbitConfig.INGESTION_ROUTING_KEY,
                        load(job.task()),cd);
                var confirmation=cd.getFuture().get(4,TimeUnit.SECONDS);
                if (!confirmation.isAck() || cd.getReturned()!=null) throw new IllegalStateException("not routed");
                // Even a confirmed message may fail to complete. Revisit unclaimed work.
                db.update("""
                    update kf_ingest_outbox set confirmed_at=now(),due_at=now()+interval '2 minutes'
                    where task_id=? and delivery=? and worker_until is null
                    """,job.task(),job.sequence());
            }catch(Exception ex){
                if(ex instanceof InterruptedException){Thread.currentThread().interrupt();return;}
                log.warn("Ingest publish deferred task={} attempt={} error={}",job.task(),job.sequence(),ex.getClass().getSimpleName());
                db.update("""
                    update kf_ingest_outbox set due_at=now()+? * interval '1 second'
                    where task_id=? and delivery=? and worker_until is null
                    """,Math.min(120,1L<<Math.min(7,job.sequence())),job.task(),job.sequence());
            }
        }
    }

    private DocumentIngestionMessage load(long task){
        return db.queryForObject("""
            select t.tenant_id,d.knowledge_base_id,d.id,v.id,t.id,v.object_key,v.original_filename,v.content_type
            from ingestion_task t join document d on d.id=t.document_id and d.tenant_id=t.tenant_id
            join document_version v on v.id=t.document_version_id and v.document_id=d.id
            where t.id=? and d.current_version_id=v.id
            """,(rs,i)->new DocumentIngestionMessage(rs.getLong(1),rs.getLong(2),rs.getLong(3),
                rs.getLong(4),rs.getLong(5),rs.getString(6),rs.getString(7),rs.getString(8)),task);
    }

    @Transactional
    public Optional<Claim> claim(long task) {
        var generations=db.query("""
            update kf_ingest_outbox o set generation=generation+1,worker_until=now()+interval '3 minutes'
            from ingestion_task t where t.id=o.task_id and o.task_id=?
             and t.status in ('PENDING','PARSING','CHUNKING','EMBEDDING')
             and (o.worker_until is null or o.worker_until<=now()) and (o.retry_after is null or o.retry_after<=now())
             and not exists(select 1 from ingestion_task later where later.document_version_id=t.document_version_id
                 and later.id>t.id)
            returning o.generation
            """,(rs,i)->rs.getLong(1),task);
        if(generations.isEmpty())return Optional.empty();
        return Optional.of(new Claim(load(task),generations.getFirst()));
    }

    public void progress(Claim claim,String stage,int percent) {
        int n=db.update("""
            with live as (
              update kf_ingest_outbox set worker_until=clock_timestamp()+interval '3 minutes'
              where task_id=? and generation=? and worker_until>clock_timestamp() returning task_id
            ) update ingestion_task t set status=?,progress=?,updated_at=now(),started_at=coalesce(started_at,now())
              from live where t.id=live.task_id and t.status not in ('COMPLETED','FAILED')
            """,claim.message().taskId(),claim.generation(),stage,percent);
        if(n!=1)throw new IllegalStateException("Ingest lease lost");
    }

    @Transactional
    public boolean retry(Claim claim){
        if(claim.generation()>=4)return false;
        long delay=5L<<claim.generation();
        int n=db.update("""
            update kf_ingest_outbox set worker_until=null,retry_after=now()+?*interval '1 second',
            due_at=now()+?*interval '1 second' where task_id=? and generation=? and worker_until>clock_timestamp()
            """,delay,delay,claim.message().taskId(),claim.generation());
        if(n==1) db.update("update ingestion_task set retry_count=retry_count+1,status='PENDING',updated_at=now() where id=?",
                claim.message().taskId());
        return true;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean owns(Claim claim){
        return !db.queryForList("""
            select task_id from kf_ingest_outbox where task_id=? and generation=? and worker_until>clock_timestamp()
            for update
            """,Long.class,claim.message().taskId(),claim.generation()).isEmpty();
    }
    // Called inside the final index transaction; rollback also restores the intent.
    @Transactional(propagation=Propagation.MANDATORY)
    public boolean retire(Claim claim) {
        return db.update("""
            delete from kf_ingest_outbox where task_id=? and generation=? and worker_until>clock_timestamp()
            """,claim.message().taskId(),claim.generation())==1;
    }
}
