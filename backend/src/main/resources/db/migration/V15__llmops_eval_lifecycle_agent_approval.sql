-- KnowFlow 3.0: LLMOps telemetry, cancellable evaluations, richer retrieval metrics,
-- and a human approval checkpoint for Agent final answers.

CREATE TABLE IF NOT EXISTS llm_call_event (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT REFERENCES organization(id) ON DELETE SET NULL,
    user_id BIGINT REFERENCES app_user(id) ON DELETE SET NULL,
    operation VARCHAR(40) NOT NULL,
    provider VARCHAR(80),
    model VARCHAR(160),
    status VARCHAR(16) NOT NULL,
    prompt_tokens BIGINT NOT NULL DEFAULT 0,
    completion_tokens BIGINT NOT NULL DEFAULT 0,
    total_tokens BIGINT NOT NULL DEFAULT 0,
    token_source VARCHAR(16) NOT NULL DEFAULT 'ESTIMATED',
    duration_ms BIGINT NOT NULL DEFAULT 0,
    estimated_cost_usd NUMERIC(18,8),
    error_type VARCHAR(160),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_llm_call_status CHECK (status IN ('SUCCESS', 'FAILED')),
    CONSTRAINT ck_llm_call_token_source CHECK (token_source IN ('PROVIDER', 'ESTIMATED', 'UNKNOWN'))
);
CREATE INDEX IF NOT EXISTS idx_llm_call_event_tenant_created
    ON llm_call_event(tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_llm_call_event_operation_model
    ON llm_call_event(operation, model, created_at DESC);

ALTER TABLE rag_eval_run
    ADD COLUMN IF NOT EXISTS processed_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS cancel_requested BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS average_precision_at_k DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS average_ndcg_at_k DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS attempt_no INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS parent_run_id BIGINT;

ALTER TABLE rag_eval_result
    ADD COLUMN IF NOT EXISTS precision_at_k DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS ndcg_at_k DOUBLE PRECISION;

ALTER TABLE agent_run
    ADD COLUMN IF NOT EXISTS approval_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS approval_comment TEXT,
    ADD COLUMN IF NOT EXISTS approved_by BIGINT REFERENCES app_user(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS approved_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS checkpoint_json JSONB NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE agent_run DROP CONSTRAINT IF EXISTS ck_agent_run_status;
ALTER TABLE agent_run ADD CONSTRAINT ck_agent_run_status
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'LIMIT_REACHED', 'FAILED', 'WAITING_APPROVAL', 'REJECTED'));
CREATE INDEX IF NOT EXISTS idx_agent_run_approval_queue
    ON agent_run(tenant_id, user_id, created_at DESC) WHERE status='WAITING_APPROVAL';

ALTER TABLE rag_eval_run
    ADD CONSTRAINT fk_rag_eval_run_parent
    FOREIGN KEY (parent_run_id) REFERENCES rag_eval_run(id) ON DELETE SET NULL;
ALTER TABLE rag_eval_run
    ADD CONSTRAINT ck_rag_eval_run_progress
    CHECK (attempt_no >= 1 AND processed_count >= 0 AND processed_count <= case_count);
CREATE INDEX IF NOT EXISTS idx_rag_eval_run_parent ON rag_eval_run(parent_run_id);
