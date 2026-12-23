CREATE TABLE kf_agent_budget(
    tenant_id bigint NOT NULL REFERENCES organization(id) ON DELETE CASCADE,
    day_utc date NOT NULL,
    used int NOT NULL CHECK (used >= 0),
    PRIMARY KEY(tenant_id,day_utc)
);
CREATE INDEX kf_review_tenant ON kf_review_run(tenant_id,updated_at DESC);
CREATE INDEX kf_review_span_started ON kf_review_span(started_at);
