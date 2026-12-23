ALTER TABLE kf_review_run
    ADD COLUMN available_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN failures int NOT NULL DEFAULT 0,
    ADD COLUMN blocked boolean NOT NULL DEFAULT false;
CREATE INDEX kf_review_due ON kf_review_run(available_at,updated_at)
    WHERE snapshot->>'phase' in ('ACTIVE','VERIFYING') AND NOT blocked;
CREATE TABLE kf_review_span(
    run_id uuid NOT NULL REFERENCES kf_review_run(id) ON DELETE CASCADE,
    attempt int NOT NULL, revision int NOT NULL,
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(), ended_at timestamptz,
    outcome text NOT NULL DEFAULT 'RUNNING', tool text, tokens int,
    PRIMARY KEY(run_id,attempt)
);
-- One row per durable intent. The queue carries a wake-up, never an authority to write.
CREATE TABLE kf_ingest_outbox(
    task_id bigint PRIMARY KEY REFERENCES ingestion_task(id) ON DELETE CASCADE,
    due_at timestamptz NOT NULL DEFAULT now(),
    delivery bigint NOT NULL DEFAULT 0,
    generation bigint NOT NULL DEFAULT 0,
    worker_until timestamptz,
    confirmed_at timestamptz
);
CREATE INDEX kf_outbox_due ON kf_ingest_outbox(due_at);
INSERT INTO kf_ingest_outbox(task_id)
 SELECT max(id) FROM ingestion_task WHERE status IN ('PENDING','PARSING','CHUNKING','EMBEDDING')
 GROUP BY document_version_id;
