-- Index section headings for Chinese phrase and domain-term matching.
CREATE INDEX IF NOT EXISTS idx_chunk_heading_trgm_gin
    ON document_chunk USING gin (heading gin_trgm_ops);

-- Per-query retrieval diagnostics and richer RAG evaluation metrics.
ALTER TABLE rag_eval_run
    ADD COLUMN IF NOT EXISTS retrieval_mode VARCHAR(32) NOT NULL DEFAULT 'HYBRID_RERANKER',
    ADD COLUMN IF NOT EXISTS average_retrieval_latency_ms DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS average_faithfulness DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS average_answer_relevancy DOUBLE PRECISION;

ALTER TABLE rag_eval_result
    ADD COLUMN IF NOT EXISTS retrieval_mode VARCHAR(32),
    ADD COLUMN IF NOT EXISTS retrieval_trace JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN IF NOT EXISTS retrieval_latency_ms BIGINT,
    ADD COLUMN IF NOT EXISTS embedding_ms BIGINT,
    ADD COLUMN IF NOT EXISTS vector_search_ms BIGINT,
    ADD COLUMN IF NOT EXISTS fusion_ms BIGINT,
    ADD COLUMN IF NOT EXISTS lexical_search_ms BIGINT,
    ADD COLUMN IF NOT EXISTS rerank_ms BIGINT,
    ADD COLUMN IF NOT EXISTS faithfulness DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS answer_relevancy DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS judge_reason TEXT,
    ADD COLUMN IF NOT EXISTS human_score SMALLINT,
    ADD COLUMN IF NOT EXISTS human_comment TEXT,
    ADD CONSTRAINT ck_rag_eval_result_human_score
        CHECK (human_score IS NULL OR human_score BETWEEN 1 AND 5);

CREATE TABLE IF NOT EXISTS rag_retrieval_trace (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    conversation_id BIGINT,
    message_id BIGINT,
    retrieval_mode VARCHAR(32) NOT NULL,
    query_text TEXT NOT NULL,
    trace_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_rag_retrieval_trace_tenant_created
    ON rag_retrieval_trace(tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_rag_retrieval_trace_message
    ON rag_retrieval_trace(tenant_id, message_id) WHERE message_id IS NOT NULL;
