package com.knowflow.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.common.BusinessException;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.security.UserPrincipal;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real PostgreSQL SQL & transactions. Mock only upstream KB guard and external services. */
class ReviewPostgresTest {
    static final PostgreSQLContainer<?> pg=new PostgreSQLContainer<>("postgres:16-alpine");
    static JdbcTemplate sql;
    static ReviewService service;
    static KnowledgeBaseService kb;
    @BeforeAll static void init(){
        pg.start();
        var ds=new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
        sql=new JdbcTemplate(ds);
        sql.execute("""
            create table organization(id bigint primary key);
            create table app_user(id bigint primary key,status text default 'ACTIVE',email text default 'a@ex.com');
            create table organization_member(organization_id bigint,user_id bigint,role text);
            create table knowledge_base(id bigint primary key);
            create table document(id bigint primary key,tenant_id bigint,name text,
              knowledge_base_id bigint,current_version_id bigint,status text);
            create table document_version(id bigint primary key,document_id bigint,status text);
            create table document_chunk(id bigint primary key,document_id bigint,tenant_id bigint,
              knowledge_base_id bigint,document_version_id bigint,content text,page_number int,chunk_index int);
            insert into organization values (1),(2);
            insert into app_user(id) values (10),(11);
            insert into organization_member values(1,10,'MEMBER'),(1,11,'MEMBER'),(2,10,'MEMBER');
            insert into knowledge_base values(20);
            insert into document values(31,1,'销售',20,41,'READY'),(32,1,'合同',20,42,'READY');
            insert into document_version values(41,31,'READY'),(42,32,'READY');
            insert into document_chunk values(51,31,1,20,41,'下单后 7 天交付',1,0),
              (52,32,1,20,42,'付款后 15 个工作日内交付',2,0);
            """);
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V20261222__agent_reviews.sql")).execute(ds);
        sql.execute("create table ingestion_task(id bigint primary key,status text,document_version_id bigint)");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V20261223__durable_execution.sql")).execute(ds);
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V20261225__agent_budget.sql")).execute(ds);
        kb=mock(KnowledgeBaseService.class);
        service=new ReviewService(sql,new TransactionTemplate(new DataSourceTransactionManager(ds)),
                kb,null,new ObjectMapper(),null,null);
    }
    @AfterAll static void close(){pg.stop();}
    static void login(long tenant,long user){
        var p=new UserPrincipal(user,tenant,"example@example.org","MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
    @BeforeEach void setup(){login(1,10);}
    @AfterEach void clear(){SecurityContextHolder.clearContext();reset(kb);}
    static ReviewService.Run create(){return service.create(UUID.randomUUID(),20,"核查交付","demo");}
    static ReviewService.Run review(){
        var r=create();
        var s=service.step(r.id(),r.rev());
        return service.step(s.id(),s.rev());
    }
    @Test void isolateAndRecheck(){
        UUID key=UUID.randomUUID();
        var r=service.create(key,20,"test","demo");
        assertEquals(r.id(),service.create(key,20,"test","demo").id());
        assertThrows(BusinessException.class,()->service.create(key,20,"changed","demo"));
        login(1,11);assertThrows(BusinessException.class,()->service.get(r.id()));
        login(2,10);assertThrows(BusinessException.class,()->service.get(r.id()));
        login(1,10);
        when(kb.require(20L)).thenThrow(BusinessException.forbidden("revoked"));
        assertThrows(BusinessException.class,()->service.get(r.id()));
    }
    @Test void lateModelResponseCannotOverwriteReclaimedStep() throws Exception {
        var slow=mock(ToolPlanner.class);
        var started=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        when(slow.next(anyString(),any(),anyInt(),isNull())).thenAnswer(inv->{
            started.countDown();
            if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("timeout");
            return new ToolPlanner.Result(new ReviewEngine.Call("abstain","old answer",List.of()),10);
        });
        var local=new ReviewService(sql,new TransactionTemplate(new DataSourceTransactionManager(sql.getDataSource())),
                kb,slow,new ObjectMapper(),null,null);
        var r=local.create(UUID.randomUUID(),20,"test stale reply","model");
        try(var threads=Executors.newVirtualThreadPerTaskExecutor()){
            var stale=threads.submit(()->{
                login(1,10);
                try{return local.step(r.id(),0);}finally{SecurityContextHolder.clearContext();}
            });
            assertTrue(started.await(5,TimeUnit.SECONDS));
            try{
                sql.update("update kf_review_run set lease_until=now()-interval '1 second' where id=?",r.id());
                var fast=mock(ToolPlanner.class);
                when(fast.next(anyString(),any(),anyInt(),isNull())).thenReturn(
                    new ToolPlanner.Result(new ReviewEngine.Call("abstain","fresh answer",List.of()),7));
                var second=new ReviewService(sql,new TransactionTemplate(new DataSourceTransactionManager(sql.getDataSource())),
                        kb,fast,new ObjectMapper(),null,null);
                assertEquals("fresh answer",second.step(r.id(),1).state().finding());
            } finally { release.countDown(); }
            var ex=assertThrows(ExecutionException.class,()->stale.get(5,TimeUnit.SECONDS));
            assertInstanceOf(BusinessException.class,ex.getCause());
            assertEquals("fresh answer",local.get(r.id()).state().finding());
            assertEquals("LEASE_EXPIRED",local.trace(r.id()).getFirst().outcome());
        }finally{sql.update("delete from kf_agent_budget");}
    }
    @Test void twoApproversCreateOneTicket() throws Exception {
        var r=review();
        var barrier=new CyclicBarrier(2);
        Callable<Integer> action=()->{
            login(1,10);
            try {
                barrier.await(5,TimeUnit.SECONDS);
                service.decide(r.id(),r.rev(),"approve");
                return 1;
            }catch(BusinessException e){assertEquals(40900,e.code());return 0;}
            finally {SecurityContextHolder.clearContext();}
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(action);var b=pool.submit(action);
            assertEquals(1,a.get()+b.get());
        }
        assertEquals(1,sql.queryForObject("select count(*) from kf_review_ticket where run_id=?",Integer.class,r.id()));
        assertEquals("已复核",service.resolve(r.id(),"已复核").resolution());
        assertThrows(BusinessException.class,()->service.resolve(r.id(),"重复"));
    }
    @Test void oldEvidenceCannotBeApproved(){
        var r=review();
        sql.update("update document set status='PROCESSING' where id=31");
        try {assertThrows(BusinessException.class,()->service.decide(r.id(),r.rev(),"approve"));}
        finally {sql.update("update document set status='READY' where id=31");}
    }
    @Test void expiredClaimIsReplaced(){
        var r=create();
        sql.update("update kf_review_run set rev=1,attempts=1,lease_until=now()+interval '30 seconds' where id=?",r.id());
        assertThrows(BusinessException.class,()->service.step(r.id(),1));
        sql.update("update kf_review_run set lease_until=now()-interval '1 second' where id=?",r.id());
        var fresh=service.step(r.id(),1);
        assertEquals(3,fresh.rev());
        assertThrows(BusinessException.class,()->service.step(r.id(),1));
    }
    @Test void exhaustedTenantMakesNoModelRequest(){
        sql.update("insert into kf_agent_budget values(1,(now() at time zone 'UTC')::date,300)");
        try {
            var model=service.create(UUID.randomUUID(),20,"需要模型","model");
            var stopped=service.step(model.id(),0);
            assertEquals(ReviewEngine.Phase.EXHAUSTED,stopped.state().phase());
            assertEquals(0,stopped.attempts());
            assertEquals(300,service.usage(20).tenantCalls());
        }finally {sql.update("delete from kf_agent_budget");}
    }
    @Test void workerCanResumeWithoutBrowser() {
        var r=create();
        var worker=new AgentDispatcher(sql,service);
        try{
            worker.execute(new AgentDispatcher.Job(r.id(),r.rev(),1,10));
            var first=service.get(r.id());
            assertEquals(1,first.attempts());
            worker.execute(new AgentDispatcher.Job(r.id(),r.rev(),1,10));
            assertEquals(1,service.get(r.id()).attempts());
            worker.execute(new AgentDispatcher.Job(r.id(),first.rev(),1,10));
            assertEquals(ReviewEngine.Phase.REVIEW,service.get(r.id()).state().phase());
            assertEquals(2,service.trace(r.id()).size());
        }finally{worker.close();}
    }
    @Test void ticketFailureRollsBackState(){
        var r=review();
        sql.update("insert into kf_review_ticket(run_id) values(?)",r.id());
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                ()->service.decide(r.id(),r.rev(),"approve"));
        assertEquals(ReviewEngine.Phase.REVIEW,service.get(r.id()).state().phase());
    }
}
