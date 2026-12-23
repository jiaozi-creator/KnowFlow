# Hybrid Retrieval & RAG Evaluation

## 1. Retrieval pipeline

KnowFlow now uses a shared `RagRetrievalService` for chat and offline evaluation:

1. Query Rewrite (chat only) produces a standalone retrieval query.
2. The configured embedding provider creates the query vector.
3. PostgreSQL/pgvector retrieves dense candidates using cosine distance.
4. PostgreSQL full-text search (`ts_rank_cd`) and `pg_trgm` retrieve lexical candidates.
5. Reciprocal Rank Fusion (RRF) combines the two ranked lists.
6. An optional Cohere-compatible reranker reorders the fused candidates.
7. The existing RAG context builder, citation validation and answer generation continue to run.

Tenant, knowledge-base, document readiness, current-version and knowledge-base ACL filters are applied inside the retrieval SQL before either candidate list is produced. The same SQL path is used for normal chat and evaluation.

### Why RRF?

Dense cosine similarity and lexical scores are not on the same scale. RRF fuses rank positions rather than adding raw scores:

`RRF(d) = 1 / (k + rank_dense(d)) + 1 / (k + rank_lexical(d))`

The current SQL uses `k = 60`. The vector and lexical ranks have equal weight in this first iteration. Do not describe this as BM25: the implementation uses PostgreSQL full-text ranking plus trigram similarity, not a dedicated BM25 engine.

### Chinese and English matching

- `tsvector` with the `simple` configuration supports token-aware matching for whitespace-separated text and English terms.
- `pg_trgm` supports substring/fuzzy matching and is useful for Chinese text and identifiers.
- This is a practical PostgreSQL hybrid baseline. If a production corpus requires better Chinese segmentation, benchmark a tokenizer-backed sparse index (for example, Elasticsearch/OpenSearch with an appropriate Chinese analyzer) before changing the storage architecture.

## 2. Reranker configuration

Default behavior is deterministic hybrid ranking; no external reranker key is required.

```dotenv
KNOWFLOW_RETRIEVAL_CANDIDATE_K=30
KNOWFLOW_RETRIEVAL_TOP_K=6
KNOWFLOW_RERANK_ENABLED=false
KNOWFLOW_RERANKER_PROVIDER=none
KNOWFLOW_RERANKER_BASE_URL=https://api.siliconflow.cn/v1
KNOWFLOW_RERANKER_API_KEY=
KNOWFLOW_RERANKER_MODEL=BAAI/bge-reranker-v2-m3
```

To enable a Cohere-compatible rerank endpoint:

```dotenv
KNOWFLOW_RERANK_ENABLED=true
KNOWFLOW_RERANKER_PROVIDER=cohere-compatible
KNOWFLOW_RERANKER_BASE_URL=https://api.siliconflow.cn/v1
KNOWFLOW_RERANKER_API_KEY=your-key
KNOWFLOW_RERANKER_MODEL=BAAI/bge-reranker-v2-m3
```

The adapter sends `POST /rerank` with `model`, `query`, `documents`, `top_n`, and `return_documents`. Confirm the exact endpoint/model availability with your provider account. If the remote reranker fails or returns no candidates, KnowFlow logs a warning and falls back to the hybrid order; it does not silently switch to a mock model.

## 3. Persisted retrieval diagnostics

Citation rows now retain:

- `similarity`: pgvector cosine similarity (`1 - cosine distance`)
- `lexical_score`: maximum of PostgreSQL full-text rank and trigram similarity
- `hybrid_score`: RRF score
- `rerank_score`: external reranker relevance score, null when reranking is disabled

These are diagnostics from different scoring spaces. Do not compare them as if they shared one calibrated scale.

## 4. Evaluation dataset contract

A dataset belongs to one knowledge base and to its creator. Each test case contains:

- `question`: user query to test
- `expected_answer`: human reference answer; stored for review, not automatically scored
- `expected_document_ids`: document IDs expected to support the answer
- `expected_keywords`: literal terms expected in the generated answer

The backend validates expected document IDs against READY documents in the selected knowledge base. Each run stores a configuration snapshot (prompt version, provider/model names, embedding dimensions, candidate K, top K and reranker settings) so later comparisons have a record of the tested configuration.

## 5. Metrics

- `Recall@K`: expected source documents found in the retrieved document set / number of expected source documents.
- `MRR`: reciprocal rank of the first retrieved expected source document.
- `Keyword coverage`: case-insensitive literal expected-keyword coverage in the generated answer. This is not semantic answer relevance or faithfulness.
- `Average latency`: measured per test case across retrieval and answer generation.

If a case has no expected document IDs, Recall@K and MRR are null for that case and excluded from aggregate averages. If a case has no expected keywords, keyword coverage is null and excluded from its aggregate average. A production-grade next iteration should add judged relevance labels, nDCG@K, faithfulness/groundedness evaluation and answer correctness review.

## 6. API

- `GET /api/evaluations/datasets`
- `POST /api/evaluations/datasets`
- `GET /api/evaluations/datasets/{datasetId}/cases`
- `POST /api/evaluations/datasets/{datasetId}/cases`
- `GET /api/evaluations/datasets/{datasetId}/runs`
- `POST /api/evaluations/datasets/{datasetId}/runs`
- `GET /api/evaluations/runs/{runId}`

Each run also stores a JSON configuration snapshot; it deliberately excludes API keys and other credentials.

All endpoints require JWT authentication. A dataset is visible only to its creator; the creator must still have access to its associated knowledge base before adding cases or running an evaluation. Runs are dispatched to a bounded background worker pool; the UI polls persisted run status and results. Progress events, cancellation and worker recovery are future work.

## 7. Windows + Docker quick start

1. Copy `.env.example` to `.env` and set a long random `JWT_SECRET`.
2. For live Qwen use `AI_PROVIDER=openai-compatible`, set `AI_API_KEY`, and keep the embedding dimensions aligned with the configured embedding model and database migration (`1024` in the current schema).
3. Optional: set the reranker variables above.
4. Run `docker compose config` to validate Compose interpolation.
5. Run `docker compose up --build -d`.
6. Check `http://localhost:8080/actuator/health` and `http://localhost:3000`.
7. The Flyway V8–V11 migrations add hybrid-search indexes, evaluation tables, citation score columns, and evaluation configuration snapshots. Existing chunks remain intact; no embedding re-index is required for these migrations.

## 8. Tests

Backend unit tests cover deterministic fallback ordering and metric calculations. Database SQL, Flyway migrations, ACL filtering, remote reranker connectivity and the full Docker stack must still be verified against a running PostgreSQL/pgvector instance and provider credentials. Use a representative labeled dataset and compare dense-only vs hybrid vs hybrid+reranker on the same corpus before claiming any quality improvement.
