package com.knowflow.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.ai.EmbeddingProvider;
import com.knowflow.common.BusinessException;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.retrieval.DocumentChunkMapper;
import com.knowflow.retrieval.VectorUtils;
import com.knowflow.security.SecurityUtils;
import com.knowflow.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.Semaphore;
import static com.knowflow.agent.ReviewEngine.*;
import com.knowflow.agent.RuntimePolicy.Outcome;

@Service
public class ReviewService {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final KnowledgeBaseService bases;
    private final ToolPlanner planner;
    private final ObjectMapper json;
    private final DocumentChunkMapper chunks;
    private final EmbeddingProvider embeddings;
    @org.springframework.beans.factory.annotation.Value("${knowflow.agent.daily-calls:300}")
    private int dailyLimit=300;
    private final Semaphore capacity = new Semaphore(8);

    public record Run(UUID id, long kb, String goal, String mode, State state, int rev, int attempts,
                      boolean busy, int failures, String failure, boolean ticket, String resolution) {}
    public record History(UUID id, String phase, String updated) {}
    public ReviewService(JdbcTemplate db, TransactionTemplate tx, KnowledgeBaseService bases,
                         ToolPlanner planner, ObjectMapper json, DocumentChunkMapper chunks,
                         EmbeddingProvider embeddings) {
        this.db=db; this.tx=tx; this.bases=bases; this.planner=planner; this.json=json;
        this.chunks=chunks; this.embeddings=embeddings;
    }
    private static BusinessException conflict() {
        return new BusinessException(HttpStatus.CONFLICT,40900,"任务已变化或正在执行，请重新读取");
    }
    private String encode(State state) {
        try { return json.writeValueAsString(state); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private State decode(String data) {
        try { return json.readValue(data,State.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    private UserPrincipal authorize(long kb) {
        var u=SecurityUtils.current();
        // Do not accept a tenant or role from an agent, browser or stale token.
        if (!Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from organization_member m join app_user u on u.id=m.user_id
             where m.organization_id=? and m.user_id=? and m.role=? and u.status='ACTIVE')
            """,Boolean.class,u.tenantId(),u.userId(),u.role())))
            throw BusinessException.forbidden("组织身份已改变，请重新登录");
        bases.require(kb);
        return u;
    }
    public Run create(UUID key, long kb, String goal, String mode) {
        var u=authorize(kb);
        if (key==null || goal==null || goal.isBlank() || goal.length()>500
                || !("demo".equals(mode)||"model".equals(mode))) throw BusinessException.badRequest("核查参数无效");
        db.update("""
            insert into kf_review_run(id,tenant_id,owner_id,kb_id,request_id,goal,mode,snapshot)
            values(?,?,?,?,?,?,?,cast(? as jsonb)) on conflict(tenant_id,owner_id,request_id) do nothing
            """,UUID.randomUUID(),u.tenantId(),u.userId(),kb,key,goal,mode,encode(State.start()));
        UUID id=db.queryForObject("select id from kf_review_run where tenant_id=? and owner_id=? and request_id=?",
                UUID.class,u.tenantId(),u.userId(),key);
        Run run=get(id);
        if (run.kb()!=kb || !run.goal().equals(goal) || !run.mode().equals(mode)) throw conflict();
        return run;
    }
    public List<History> history(long kb) {
        var u=authorize(kb);
        return db.query("""
            select id,case when blocked then 'BLOCKED' when exists(select 1 from kf_review_ticket t
                where t.run_id=kf_review_run.id and t.resolved_at is not null) then 'RESOLVED'
                else snapshot->>'phase' end,updated_at from kf_review_run
            where tenant_id=? and owner_id=? and kb_id=? order by updated_at desc limit 30
            """,(rs,i)->new History(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3)),
                u.tenantId(),u.userId(),kb);
    }
    private static final String LIVE = """
        from document_chunk c join document d on d.id=c.document_id and d.tenant_id=c.tenant_id
        join document_version v on v.id=c.document_version_id and v.document_id=d.id
        where c.tenant_id=? and c.knowledge_base_id=? and d.knowledge_base_id=c.knowledge_base_id
        and d.current_version_id=c.document_version_id and d.status='READY' and v.status='READY'
        """;
    private void verify(long kb, State s) {
        var u=authorize(kb);
        if (s.evidence().isEmpty()) return;
        String marks=String.join(",",Collections.nCopies(s.evidence().size(),"?"));
        List<Object> args=new ArrayList<>(List.of(u.tenantId(),kb));
        s.evidence().forEach(row->args.add(row.id()));
        List<Source> live=db.query("select c.id,d.id,d.name,c.page_number,left(c.content,900) "+LIVE+
                " and c.id in ("+marks+")", (rs,i)->new Source(rs.getLong(1),rs.getLong(2),
                rs.getString(3),rs.getObject(4,Integer.class),rs.getString(5)),args.toArray());
        if (!new HashSet<>(live).containsAll(s.evidence()))
            throw BusinessException.forbidden("文档已更新或失效，请重新核查");
    }
    public Run get(UUID id) {
        var u=SecurityUtils.current();
        List<Run> found=db.query("""
            select r.*,r.lease_until>clock_timestamp() busy,t.run_id is not null ticket,t.resolution
            from kf_review_run r left join kf_review_ticket t on r.id=t.run_id
            where r.id=? and r.tenant_id=? and r.owner_id=? and not r.blocked
            """,(rs,i)->new Run(id,rs.getLong("kb_id"),rs.getString("goal"),rs.getString("mode"),
                decode(rs.getString("snapshot")),rs.getInt("rev"),rs.getInt("attempts"),
                rs.getBoolean("busy"),rs.getInt("failures"),rs.getString("failure"),rs.getBoolean("ticket"),rs.getString("resolution")),
                id,u.tenantId(),u.userId());
        if (found.isEmpty()) throw BusinessException.notFound("核查不存在");
        Run run=found.getFirst();
        verify(run.kb(),run.state());
        return run;
    }
    private List<Source> search(long kb,String tool,String query) {
        var u=authorize(kb);
        if (tool.equals("literal_search")) {
            return db.query("""
                select distinct on (d.id) c.id,d.id,d.name,c.page_number,left(c.content,900)
                """+LIVE+"""
                 and strpos(lower(left(c.content,900)),lower(?))>0
                 order by d.id,c.chunk_index,c.id limit 6
                """,(rs,i)->new Source(rs.getLong(1),rs.getLong(2),rs.getString(3),
                    rs.getObject(4,Integer.class),rs.getString(5)),u.tenantId(),kb,query);
        }
        var vector=embeddings.embed(List.of(query)).getFirst();
        var dense=chunks.search(u.tenantId(),u.userId(),u.role(),VectorUtils.toPgBigintArray(List.of(kb)),
                VectorUtils.toPgVector(vector),18).stream().filter(x->x.similarity()!=null && x.similarity()>=0.08)
                .map(x->new Source(x.chunkId(),x.documentId(),x.documentName(),x.pageNumber(),
                        x.content().codePoints().limit(900).collect(StringBuilder::new,
                                StringBuilder::appendCodePoint,StringBuilder::append).toString())).toList();
        if (!tool.equals("hybrid_search"))return dense.stream().limit(6).toList();
        var terms=Fusion.terms(query).stream().distinct().limit(12).toList();
        if(terms.isEmpty())return dense.stream().limit(6).toList();
        String filters=String.join(" or ",Collections.nCopies(terms.size(),"strpos(lower(left(c.content,900)),?)>0"));
        List<Object> args=new ArrayList<>(List.of(u.tenantId(),kb));
        args.addAll(terms);
        var sparse=db.query("select c.id,d.id,d.name,c.page_number,left(c.content,900) "+LIVE+
                " and ("+filters+") order by c.id desc limit 150",(rs,i)->new Source(rs.getLong(1),
                rs.getLong(2),rs.getString(3),rs.getObject(4,Integer.class),rs.getString(5)),args.toArray());
        return Fusion.rank(query,sparse,dense);
    }

    public Run step(UUID id, int rev) {
        Run run=get(id);
        if (run.rev()!=rev || !runnable(run.state()) || run.busy()) throw conflict();
        if (!capacity.tryAcquire()) throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,42900,"执行槽已满");
        try {
            if (run.attempts()>=MAX_CALLS) return saveDecision(run,exhausted(run.state()));
            // Never hold the claim transaction across a model/network call.
            var u=SecurityUtils.current();
            boolean admitted=Boolean.TRUE.equals(tx.execute(status->{
                if(run.mode().equals("model") && !charge(run,u))return false;
            int changed=db.update("""
                update kf_review_run set lease_until=clock_timestamp()+interval '90 seconds',
                  rev=rev+1,attempts=attempts+1,updated_at=now(),failure=null
                where id=? and tenant_id=? and owner_id=? and rev=? and attempts<8 and not blocked
                  and (lease_until is null or lease_until<=clock_timestamp())
                  and snapshot->>'phase' in ('ACTIVE','VERIFYING')
                """,id,u.tenantId(),u.userId(),rev);
            if (changed!=1) throw conflict();
            db.update("update kf_review_span set ended_at=now(),outcome='LEASE_EXPIRED' where run_id=? and ended_at is null",id);
            db.update("insert into kf_review_span(run_id,attempt,revision) values(?,?,?)",id,run.attempts()+1,rev+1);
            return true;
            }));
            if(!admitted)return get(id);
            Outcome outcome=Outcome.SUCCESS;
            String error=null,tool=null;
            Integer tokens=null;
            State next=run.state();
            try {
                var result=run.mode().equals("demo") ? new ToolPlanner.Result(demo(run.state()),null)
                        : planner.next(run.goal(),run.state(),run.attempts()+1,run.failure());
                tokens=result.tokens();
                var call=result.call();
                if(run.state().phase()==Phase.VERIFYING) next=verdict(run.state(),call);
                else {
                    next=advance(run.state(),call,(name,q)->search(run.kb(),name,q));
                    if(next.phase()==Phase.REVIEW && run.mode().equals("model"))next=checkDraft(next);
                }
                tool=call.tool();
            } catch (BusinessException ex) {
                throw ex;
            } catch (ToolPlanner.Permanent ex) {
                outcome=Outcome.UNAVAILABLE;
                error="模型配置或请求不受支持，请检查服务端";
            } catch (IllegalArgumentException ex) {
                outcome=Outcome.INVALID_TOOL;
                error="无效、重复的工具调用或无效引文，请改用新关键词或停止";
            } catch (Exception ex) {
                outcome=Outcome.RETRY;
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                    outcome=Outcome.INTERRUPTED;
                }
                error="模型或检索服务暂不可用";
            }
            var plan=RuntimePolicy.after(outcome,run.failures(),run.attempts()+1);
            if(plan.stop())next=ReviewEngine.stop(next,Objects.toString(error,"无法继续"));
            if (run.attempts()+1>=MAX_CALLS && runnable(next)) next=exhausted(next);
            verify(run.kb(),next);
            finish(run,u,next,plan,outcome,error,tool,tokens);
            return get(id);
        } finally { capacity.release(); }
    }
    // Called in the same transaction as claiming the revision. A losing worker rolls back its debit.
    private boolean charge(Run run, UserPrincipal u) {
        int paid=dailyLimit<=0?0:db.update("""
            insert into kf_agent_budget(tenant_id,day_utc,used)
            values(?, (now() at time zone 'UTC')::date,1)
            on conflict(tenant_id,day_utc) do update set used=kf_agent_budget.used+1
            where kf_agent_budget.used<?
            """,u.tenantId(),dailyLimit);
        if(paid==1)return true;
        int n=db.update("""
            update kf_review_run set rev=rev+1,snapshot=cast(? as jsonb),lease_until=null,updated_at=now()
            where id=? and tenant_id=? and owner_id=? and rev=? and (lease_until is null or lease_until<=now())
            """,encode(ReviewEngine.stop(run.state(),"组织今日模型调用额度已用完（UTC）")),run.id(),
            u.tenantId(),u.userId(),run.rev());
        if(n!=1)throw conflict();
        db.update("update kf_review_span set outcome='LEASE_EXPIRED',ended_at=now() where run_id=? and ended_at is null",run.id());
        return false;
    }
    public record Usage(int tenantCalls,int dailyLimit,long active,long pending,long retries,long reportedTokens) {}
    public Usage usage(long kb) {
        var u=authorize(kb);
        // Expose only the tenant's aggregate budget. All task counts below are scoped to this user and KB.
        return db.queryForObject("""
            with mine as (
                select id,snapshot->>'phase' phase,blocked from kf_review_run
                 where tenant_id=? and owner_id=? and kb_id=?
            ), spans as (
                select outcome,tokens from kf_review_span join mine on mine.id=run_id
                where started_at>=(date_trunc('day',now() at time zone 'UTC') at time zone 'UTC')
            )
            select coalesce((select used from kf_agent_budget where tenant_id=?
                and day_utc=(now() at time zone 'UTC')::date),0),
                (select count(*) from mine where phase in ('ACTIVE','VERIFYING') and not blocked),
                (select count(*) from mine where phase='REVIEW' and not blocked),
                (select count(*) from spans where outcome in ('RETRY','INVALID_TOOL','LEASE_EXPIRED','INTERRUPTED')),
                (select coalesce(sum(tokens),0) from spans)
            """,(rs,i)->new Usage(rs.getInt(1),Math.max(0,dailyLimit),rs.getLong(2),rs.getLong(3),
                rs.getLong(4),rs.getLong(5)),u.tenantId(),u.userId(),kb,u.tenantId());
    }
    private void finish(Run run,UserPrincipal u,State next,RuntimePolicy.Schedule plan,
                        Outcome outcome,String error,String tool,Integer tokens) {
        tx.executeWithoutResult(status->{
            int n=db.update("""
                update kf_review_run set snapshot=cast(? as jsonb),lease_until=null,rev=rev+1,
                    failure=?,updated_at=now(),failures=?,available_at=now()+? * interval '1 second'
                where id=? and tenant_id=? and owner_id=? and rev=? and lease_until>clock_timestamp()
                """,encode(next),error,plan.failures(),plan.delaySeconds(),run.id(),u.tenantId(),u.userId(),run.rev()+1);
            if(n!=1)throw conflict();
            db.update("""
                update kf_review_span set ended_at=clock_timestamp(),outcome=?,tool=?,tokens=?
                where run_id=? and revision=?
                """,outcome.name(),tool,tokens,run.id(),run.rev()+1);
        });
    }
    public record Span(int attempt,String outcome,String tool,Integer tokens,long millis) {}
    public List<Span> trace(UUID id) {
        get(id);
        return db.query("""
            select attempt,outcome,tool,tokens,
              (1000*extract(epoch from coalesce(ended_at,clock_timestamp())-started_at))::bigint
            from kf_review_span where run_id=? order by attempt
            """,(rs,i)->new Span(rs.getInt(1),rs.getString(2),rs.getString(3),
                    rs.getObject(4,Integer.class),rs.getLong(5)),id);
    }
    // Only the current user's resolved tickets with still-live, overlapping evidence.
    public record Precedent(UUID id,String resolution,int sharedSources) {}
    public List<Precedent> precedents(UUID id) {
        Run r=get(id);
        if(r.state().evidence().isEmpty())return List.of();
        var u=SecurityUtils.current();
        var candidates=db.query("""
            select t.run_id from kf_review_ticket t join kf_review_run r on r.id=t.run_id
            where r.tenant_id=? and r.owner_id=? and r.kb_id=? and t.resolved_at is not null
            and r.id<>? order by t.resolved_at desc limit 12
            """,(rs,i)->rs.getObject(1,UUID.class),u.tenantId(),u.userId(),r.kb(),id);
        var result=new ArrayList<Precedent>();
        Set<Long> current=new HashSet<>();
        r.state().evidence().forEach(x->current.add(x.id()));
        for(var key:candidates){
            try {
                var old=get(key);
                int n=(int)old.state().quotes().stream().map(Quote::id).distinct().filter(current::contains).count();
                if(n>0)result.add(new Precedent(key,old.resolution(),n));
            } catch(BusinessException stale) { /* revoked or superseded evidence */ }
        }
        verify(r.kb(),r.state());
        return result.stream().sorted(Comparator.comparingInt(Precedent::sharedSources).reversed()).limit(3).toList();
    }
    public Run decide(UUID id, int rev, String decision) {
        Run run=get(id);
        if (run.rev()!=rev || decision==null) throw conflict();
        State next;
        try { next=ReviewEngine.decide(run.state(),decision); }
        catch (IllegalArgumentException|IllegalStateException e) { throw conflict(); }
        return saveDecision(run,next);
    }
    private Run saveDecision(Run run, State next) {
        var u=SecurityUtils.current();
        return tx.execute(status->{
            verify(run.kb(),next);
            int n=db.update("""
                update kf_review_run set snapshot=cast(? as jsonb),rev=rev+1,lease_until=null,
                    failure=null,updated_at=now() where id=? and tenant_id=? and owner_id=? and rev=?
                """,encode(next),run.id(),u.tenantId(),u.userId(),run.rev());
            if (n!=1) throw conflict();
            db.update("update kf_review_span set ended_at=clock_timestamp(),outcome=? where run_id=? and ended_at is null",
                    next.phase().name(),run.id());
            if (next.phase()==Phase.APPROVED)
                db.update("insert into kf_review_ticket(run_id) values(?)",run.id());
            return get(run.id());
        });
    }
    public Run resolve(UUID id, String text) {
        if (text==null || text.isBlank() || text.length()>500) throw BusinessException.badRequest("请填写复核结论");
        return tx.execute(status->{
            Run run=get(id);
            if (!run.ticket() || db.update("""
                update kf_review_ticket set resolved_at=now(),resolution=?
                where run_id=? and resolved_at is null
                """,text.strip(),id)!=1) throw conflict();
            return get(id);
        });
    }
}
