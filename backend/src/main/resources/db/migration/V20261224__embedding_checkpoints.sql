ALTER TABLE kf_ingest_outbox ADD COLUMN retry_after timestamptz;
CREATE TABLE kf_vector_stage(
    task_id bigint NOT NULL REFERENCES kf_ingest_outbox(task_id) ON DELETE CASCADE,
    chunk_index int NOT NULL, signature text NOT NULL,
    page_number int, heading varchar(500), content text NOT NULL,
    token_count int NOT NULL, embedding vector(1024) NOT NULL,
    PRIMARY KEY(task_id,chunk_index)
);
