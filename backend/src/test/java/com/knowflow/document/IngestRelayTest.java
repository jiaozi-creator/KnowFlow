package com.knowflow.document;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class IngestRelayTest {
    @Test void rollbackReclaimAndPromote() {
        var image=DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres");
        try(var pg=new PostgreSQLContainer<>(image)) {
            pg.start();
            var ds=new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            Flyway.configure().dataSource(ds).load().migrate();
            var sql=new JdbcTemplate(ds);
            var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
            var relay=new IngestRelay(sql,null);
            var stage=new EmbeddingStage(sql);
            sql.execute("""
                insert into organization(id,name,slug) values(1,'test','test');
                insert into app_user(id,email,password_hash,display_name) values(1,'one@example.org','dummy','one');
                insert into knowledge_base(id,tenant_id,name,created_by) values(1,1,'demo',1);
                insert into document(id,tenant_id,knowledge_base_id,name,file_type,status,uploaded_by)
                  values(1,1,1,'demo','MD','PROCESSING',1);
                insert into document_version(id,tenant_id,document_id,version_no,object_key,original_filename,file_size,status)
                  values(1,1,1,1,'object','demo.md',50,'UPLOADED');
                update document set current_version_id=1;
                insert into ingestion_task(id,tenant_id,document_id,document_version_id,status) values(1,1,1,1,'PENDING');
                """);
            tx.executeWithoutResult(status->{relay.enqueue(1);status.setRollbackOnly();});
            assertTrue(relay.claim(1).isEmpty());
            tx.executeWithoutResult(status->relay.enqueue(1));
            var old=relay.claim(1).orElseThrow();
            assertTrue(relay.claim(1).isEmpty());
            var batch=List.of(new TextChunker.Chunk(0,1,null,"标准交付时限"));
            var vec=new float[1024];vec[0]=1;
            tx.executeWithoutResult(status->stage.checkpoint(old,"v1",batch,List.of(vec)));
            sql.update("update kf_ingest_outbox set worker_until=now()-interval '1 second'");
            var fresh=relay.claim(1).orElseThrow();
            assertFalse(relay.retire(old));
            assertThrows(IllegalStateException.class,()->relay.progress(old,"EMBEDDING",70));
            assertTrue(stage.reusable(1,"v1",batch));
            assertFalse(stage.reusable(1,"v2",batch));
            assertThrows(IllegalStateException.class,()->tx.executeWithoutResult(
                    status->stage.promote(fresh,"v1",2)));
            assertEquals(0,sql.queryForObject("select count(*) from document_chunk",Integer.class));
            tx.executeWithoutResult(status->{
                assertTrue(relay.owns(fresh));
                stage.promote(fresh,"v1",1);
                assertTrue(relay.retire(fresh));
            });
            assertEquals(1,sql.queryForObject("select count(*) from document_chunk",Integer.class));
            assertFalse(stage.reusable(1,"v1",batch));
        }
    }
}
