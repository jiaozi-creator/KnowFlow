CREATE TABLE rag_eval_dataset (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    knowledge_base_id BIGINT NOT NULL REFERENCES knowledge_base(id) ON DELETE CASCADE,
    created_by BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    name VARCHAR(160) NOT NULL,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_rag_eval_dataset_owner ON rag_eval_dataset(tenant_id, created_by, updated_at DESC);

CREATE TABLE rag_eval_case (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    dataset_id BIGINT NOT NULL REFERENCES rag_eval_dataset(id) ON DELETE CASCADE,
    question TEXT NOT NULL,
    expected_answer TEXT,
    -- Comma-separated source document IDs and newline-separated expected keywords.
    -- Plain text is intentional: it keeps the evaluation fixture portable and editable.
    expected_document_ids TEXT NOT NULL DEFAULT '',
    expected_keywords TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_rag_eval_case_dataset ON rag_eval_case(tenant_id, dataset_id, id);

CREATE TABLE rag_eval_run (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    dataset_id BIGINT NOT NULL REFERENCES rag_eval_dataset(id) ON DELETE CASCADE,
    created_by BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    case_count INT NOT NULL DEFAULT 0,
    success_count INT NOT NULL DEFAULT 0,
    recall_at_k DOUBLE PRECISION,
    mrr DOUBLE PRECISION,
    keyword_coverage DOUBLE PRECISION,
    average_latency_ms DOUBLE PRECISION,
    error_message TEXT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ
);
CREATE INDEX idx_rag_eval_run_dataset ON rag_eval_run(tenant_id, dataset_id, started_at DESC);

CREATE TABLE rag_eval_result (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    run_id BIGINT NOT NULL REFERENCES rag_eval_run(id) ON DELETE CASCADE,
    case_id BIGINT NOT NULL REFERENCES rag_eval_case(id) ON DELETE CASCADE,
    retrieved_document_ids TEXT NOT NULL DEFAULT '',
    recall_at_k DOUBLE PRECISION,
    reciprocal_rank DOUBLE PRECISION,
    keyword_coverage DOUBLE PRECISION,
    latency_ms BIGINT NOT NULL,
    answer TEXT,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE(run_id, case_id)
);
CREATE INDEX idx_rag_eval_result_run ON rag_eval_result(tenant_id, run_id, id);
