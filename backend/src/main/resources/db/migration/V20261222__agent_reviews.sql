CREATE TABLE kf_review_run (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    owner_id BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    kb_id BIGINT NOT NULL REFERENCES knowledge_base(id) ON DELETE CASCADE,
    request_id UUID NOT NULL,
    goal VARCHAR(500) NOT NULL,
    mode TEXT NOT NULL CHECK (mode IN ('demo','model')),
    snapshot JSONB NOT NULL,
    rev INTEGER NOT NULL DEFAULT 0,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 8),
    lease_until TIMESTAMPTZ,
    failure TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id,owner_id,request_id)
);
CREATE INDEX kf_review_history ON kf_review_run(tenant_id,owner_id,kb_id,updated_at DESC);
CREATE TABLE kf_review_ticket (
    run_id UUID PRIMARY KEY REFERENCES kf_review_run(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    resolution VARCHAR(500)
);
