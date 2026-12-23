package com.knowflow.document;

import com.knowflow.retrieval.VectorUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class EmbeddingStage {
    private final JdbcTemplate db;
    public EmbeddingStage(JdbcTemplate db){this.db=db;}

    public boolean reusable(long task,String signature,List<TextChunker.Chunk> batch){
        var saved=db.query("""
            select chunk_index,page_number,heading,content from kf_vector_stage
             where task_id=? and signature=? and chunk_index between ? and ? order by chunk_index
            """,(r,i)->new TextChunker.Chunk(r.getInt(1),r.getObject(2,Integer.class),r.getString(3),r.getString(4)),
                task,signature,batch.getFirst().index(),batch.getLast().index());
        return saved.equals(batch);
    }
    @Transactional
    public void checkpoint(IngestRelay.Claim claim,String signature,List<TextChunker.Chunk> batch,List<float[]> vectors){
        long task=claim.message().taskId();
        if (vectors==null || vectors.size()!=batch.size())throw new IllegalArgumentException("向量数量不匹配");
        // Lock the lease row, never during embedding RPC.
        if(db.queryForList("""
              select task_id from kf_ingest_outbox where task_id=? and generation=?
               and worker_until>clock_timestamp() for update
              """,Long.class,task,claim.generation()).isEmpty())throw new IllegalStateException("lease lost");
        for(int i=0;i<batch.size();i++){
            var c=batch.get(i);
            if(vectors.get(i).length!=1024)throw new IllegalArgumentException("需要 1024 维嵌入");
            db.update("""
                insert into kf_vector_stage(task_id,chunk_index,signature,page_number,heading,content,token_count,embedding)
                values(?,?,?,?,?,?,?,cast(? as vector))
                on conflict(task_id,chunk_index) do update set signature=excluded.signature,
                page_number=excluded.page_number,heading=excluded.heading,content=excluded.content,
                token_count=excluded.token_count,embedding=excluded.embedding
                """,task,c.index(),signature,c.pageNumber(),c.heading(),c.content(),
                    Math.max(1,c.content().length()/3),VectorUtils.toPgVector(vectors.get(i)));
        }
    }
    public void promote(IngestRelay.Claim claim,String signature,int expected) {
        var m=claim.message();
        if(expected<1)throw new IllegalArgumentException("empty index");
        int inserted=db.update("""
            insert into document_chunk(tenant_id,knowledge_base_id,document_id,document_version_id,
                chunk_index,page_number,heading,content,token_count,embedding)
            select ?,?,?,?,chunk_index,page_number,heading,content,token_count,embedding
            from kf_vector_stage where task_id=? and signature=? and chunk_index>=0 and chunk_index<?
            """,m.tenantId(),m.knowledgeBaseId(),m.documentId(),m.versionId(),m.taskId(),signature,expected);
        if(inserted!=expected)throw new IllegalStateException("incomplete index");
    }
}
