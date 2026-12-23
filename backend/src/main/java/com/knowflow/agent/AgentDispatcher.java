package com.knowflow.agent;

import com.knowflow.common.BusinessException;
import com.knowflow.security.UserPrincipal;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;

@Component
@ConditionalOnProperty(name="knowflow.agent.worker",matchIfMissing=true)
public class AgentDispatcher {
    private final JdbcTemplate db;
    private final ReviewService reviews;
    private final ExecutorService pool=Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore slots=new Semaphore(4);
    private final Logger log=LoggerFactory.getLogger(getClass());
    record Job(UUID id,int rev,long tenant,long owner) {}
    public AgentDispatcher(JdbcTemplate db, ReviewService reviews){this.db=db;this.reviews=reviews;}

    // Short dispatch reservation. The revision-fenced execution lease lives in ReviewService.
    List<Job> reserve() {
        return db.query("""
            with candidate as (
             select id from kf_review_run
             where snapshot->>'phase' in ('ACTIVE','VERIFYING') and not blocked and available_at<=now()
              and (lease_until is null or lease_until<=now())
             order by available_at,updated_at,id limit 1 for update skip locked
            )
            update kf_review_run r set available_at=now()+interval '10 seconds'
            from candidate c where c.id=r.id
            returning r.id,r.rev,r.tenant_id,r.owner_id
            """,(rs,i)->new Job(rs.getObject(1,UUID.class),rs.getInt(2),rs.getLong(3),rs.getLong(4)));
    }
    @Scheduled(fixedDelayString="${knowflow.agent.poll-ms:600}")
    public void tick() {
        for(int i=0;i<4 && slots.tryAcquire();i++){
            boolean submitted=false;
            try {
                var jobs=reserve();
                if(jobs.isEmpty()) return;
                pool.submit(()->{try{execute(jobs.getFirst());}finally{slots.release();}});
                submitted=true;
            } finally { if(!submitted)slots.release(); }
        }
    }
    void execute(Job job) {
        var previous=SecurityContextHolder.getContext();
        try {
            var identity=db.query("""
                select u.email,m.role from organization_member m
                join app_user u on u.id=m.user_id
                where m.organization_id=? and m.user_id=? and u.status='ACTIVE'
                """,(rs,i)->new UserPrincipal(job.owner(),job.tenant(),rs.getString(1),rs.getString(2)),
                    job.tenant(),job.owner());
            if(identity.size()!=1){block(job);return;}
            var context=SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(identity.getFirst(),null,List.of()));
            SecurityContextHolder.setContext(context);
            reviews.step(job.id(),job.rev());
        }catch(BusinessException e) {
            if(e.status().value()==403 || e.status().value()==404)block(job);
        }catch(Exception e){
            log.warn("Agent worker retry pending run={} type={}",job.id(),e.getClass().getSimpleName());
        }finally {SecurityContextHolder.setContext(previous);}
    }
    private void block(Job job){
        db.update("""
          with closed as (update kf_review_run set blocked=true,lease_until=null,rev=rev+1,failure='权限或证据发生变化'
          where id=? and rev in (?,?) and snapshot->>'phase' in ('ACTIVE','VERIFYING') returning id)
          update kf_review_span set ended_at=clock_timestamp(),outcome='BLOCKED'
          where run_id in (select id from closed) and ended_at is null
          """,job.id(),job.rev(),job.rev()+1);
    }
    @PreDestroy public void close(){pool.shutdownNow();}
}
