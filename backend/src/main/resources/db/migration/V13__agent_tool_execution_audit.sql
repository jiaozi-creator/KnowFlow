CREATE TABLE IF NOT EXISTS agent_tool_execution (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    tool_name VARCHAR(120) NOT NULL,
    arguments_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    result_excerpt TEXT,
    status VARCHAR(24) NOT NULL,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_agent_tool_execution_tenant_created
    ON agent_tool_execution(tenant_id, created_at DESC);
