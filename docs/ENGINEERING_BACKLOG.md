# KnowFlow 3.0 Engineering Backlog

## Delivered in 2.2.0 source

- [x] Selectable `DENSE_ONLY`, `HYBRID` and `HYBRID_RERANKER` retrieval modes.
- [x] Shared retrieval pipeline for chat, offline evaluation and Agent tools.
- [x] pgvector dense candidates + PostgreSQL full-text/trigram/Chinese n-gram lexical candidates.
- [x] RRF rank fusion and optional Cohere-compatible reranker with safe fallback.
- [x] Per-query persisted vector, lexical, fused, reranked and final candidate trace with stage timings.
- [x] Retrieval trace API and frontend observability workspace.
- [x] Chinese NFKC normalization, configurable domain dictionary, CJK bigram/trigram query terms.
- [x] Evaluation run mode snapshots and three-mode sequential comparison UI.
- [x] Recall@K, MRR, keyword coverage, retrieval latency and end-to-end latency.
- [x] Model-as-judge Faithfulness and Answer Relevancy (nullable when judge is disabled or response is invalid).
- [x] Per-result human 1–5 rating and comment API/UI.
- [x] OpenAI-compatible Function Calling in the chat provider.
- [x] Bounded Agent loop with ACL-protected `search_knowledge_base`, tool audit log and retrieval trace.
- [x] MCP `server/discover`, `tools/list`, `tools/call` with modern 2026-07-28 metadata/header checks and legacy 2025-era JSON-POST handshake compatibility.
- [x] Unit tests for RRF, retrieval modes, Chinese query analysis, LLM judge parsing and tool-call response parsing.

## Verification still required in a local environment

- [ ] Run `mvn test` with Java 21 and Maven.
- [ ] Run `npm ci && npm run build && npm run lint` with Node 22.
- [ ] Run `docker compose config` and `docker compose up --build -d`.
- [ ] Verify Flyway V8–V13 on a clean database and on a copy of an existing V11 database.
- [ ] Verify ACL behavior with OWNER, ADMIN, MEMBER, PRIVATE, DEPARTMENT and MEMBER-visible knowledge bases.
- [ ] Verify the lexical SQL and query plan using `EXPLAIN (ANALYZE, BUFFERS)` on PostgreSQL/pgvector.
- [ ] Verify remote reranker endpoint/model and confirm `rerankerApplied=true` in traces.
- [ ] Run Dense-only, Hybrid and Hybrid+Reranker on the same manually labelled corpus and dataset; publish no metric claim before this experiment.
- [ ] Validate modern MCP clients against `/api/mcp`, including Origin and required request headers.

## Next engineering slices

1. Add JSONL import/export for evaluation datasets and result artifacts.
2. Add Precision@K, nDCG@K, citation precision/recall and confidence intervals.
3. Add judge-model configuration, sampling controls and prompt/version registry.
4. Add evaluation progress events, cancellation and worker recovery.
5. Add richer Chinese tokenizer experiments (Jieba/IK/OpenSearch) and compare against the PostgreSQL n-gram baseline.
6. Add agent checkpoints, timeouts, per-tool budgets and explicit approval for side-effecting tools.
7. Add MCP resources/prompts, subscriptions and request-scoped progress streaming if required.


## Delivered in 2.3.0 source

- [x] Persist Agent runs with tenant/user ownership, request scope, status, final answer, tool count and duration.
- [x] Persist ordered model/tool steps with status, duration and bounded input/output summaries.
- [x] Add Agent run history and detail APIs plus a frontend execution timeline.
- [x] Validate selected knowledge-base ACLs before starting an Agent run.
- [x] Add a total tool-call budget and repeated-query reuse to reduce runaway loops and redundant retrieval.
- [x] Apply separate user-level Redis budgets to Agent task starts and Agent/MCP retrieval tool calls.
- [x] Harden MCP argument validation and redact internal exception details.
- [x] Add Flyway V14 and focused unit tests.
- [x] Add Windows Docker start/stop and local backend/frontend verification scripts.

## 2.4 candidate work delivered in 3.0.0

The following former next slices are now implemented in 3.0.0: LLMOps telemetry, Agent timeout/final-answer review/retry, MCP Resources/Prompts, evaluation progress/cancel/retry, Precision@K and nDCG@K.

## Delivered in 3.0.0 source

- Tenant-scoped LLMOps telemetry and configurable operation-specific cost estimates.
- Evaluation processed count, cooperative cancellation, retry lineage, Precision@K and nDCG@K.
- Agent final-answer review checkpoint, approve/reject and failed-run retry.
- MCP Resources and Prompts read/list methods with knowledge-base ACL checks.

## Remaining after 3.0.0

- Durable mid-tool Agent state restoration (serialized conversation checkpoint and resume from last confirmed tool boundary).
- Worker crash recovery and lease-based evaluation resumption across process restarts.
- MCP subscriptions, resource update notifications and prompt versioning.
- Provider-specific model pricing catalog and invoice reconciliation.
- Production load tests, PostgreSQL query-plan baselines and end-to-end MCP client certification.
