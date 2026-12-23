CREATE TABLE IF NOT EXISTS agent_run (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    message TEXT NOT NULL,
    knowledge_base_ids JSONB NOT NULL DEFAULT '[]'::jsonb,
    provider VARCHAR(80),
    model VARCHAR(160),
    status VARCHAR(24) NOT NULL DEFAULT 'RUNNING',
    answer TEXT,
    error_message TEXT,
    tool_call_count INTEGER NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    CONSTRAINT ck_agent_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'LIMIT_REACHED', 'FAILED')),
    CONSTRAINT uq_agent_run_scope UNIQUE (id, tenant_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_agent_run_user_created
    ON agent_run(tenant_id, user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS agent_run_step (
    id BIGSERIAL PRIMARY KEY,
    run_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    step_no INTEGER NOT NULL,
    step_type VARCHAR(32) NOT NULL,
    tool_name VARCHAR(120),
    model_name VARCHAR(160),
    status VARCHAR(24) NOT NULL,
    input_summary TEXT,
    output_summary TEXT,
    input_chars INTEGER NOT NULL DEFAULT 0,
    output_chars INTEGER NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_agent_run_step_no UNIQUE (run_id, step_no),
    CONSTRAINT fk_agent_run_step_scope FOREIGN KEY (run_id, tenant_id, user_id)
        REFERENCES agent_run(id, tenant_id, user_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_agent_run_step_scope
    ON agent_run_step(tenant_id, user_id, run_id, step_no);
