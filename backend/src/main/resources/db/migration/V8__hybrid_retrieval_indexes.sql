-- Hybrid retrieval: PostgreSQL full-text search + trigram matching.
-- pg_trgm helps Chinese substring matching and identifiers; full-text search
-- provides token-aware ranking for languages separated by whitespace.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

ALTER TABLE document_chunk
    ADD COLUMN IF NOT EXISTS search_vector tsvector
    GENERATED ALWAYS AS (
        to_tsvector('simple', coalesce(heading, '') || ' ' || coalesce(content, ''))
    ) STORED;

CREATE INDEX IF NOT EXISTS idx_chunk_search_vector_gin
    ON document_chunk USING gin (search_vector);

CREATE INDEX IF NOT EXISTS idx_chunk_content_trgm_gin
    ON document_chunk USING gin (content gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_chunk_tenant_kb_version
    ON document_chunk (tenant_id, knowledge_base_id, document_version_id);
