# KnowFlow 2.2 — Engineering Roadmap

> Product direction: an enterprise knowledge and agent platform built on a Java business core, measurable RAG retrieval, and auditable tool execution. This roadmap distinguishes existing capabilities from planned work; do not describe planned items as implemented in a résumé.

## Product principles

1. **Evidence before generation**: retrieval results and citations are first-class records; unsupported questions should be refused.
2. **Tenant isolation by construction**: every query, chunk, file, conversation, trace, and tool execution is scoped to a tenant and authorized principal.
3. **Replaceable model layer**: chat, embedding, reranking, and optional vision providers are independently configurable.
4. **Observable and reproducible**: prompts, model identifiers, retrieval settings, latency, token usage, citations, and errors are traceable.
5. **Async ingestion, bounded execution**: ingestion and agent tools use explicit task states, timeouts, retry policies, and idempotency.

## Target architecture

```text
React + TypeScript Console
  ├─ Knowledge bases / documents / ACL
  ├─ Chat playground / citations / feedback
  ├─ Model & prompt configuration
  ├─ Agent workflow editor / run trace
  └─ Evaluation datasets / experiment comparison
             │ REST + SSE
Spring Boot API (Java 21)
  ├─ Identity, tenant, organization, ACL
  ├─ Knowledge & document lifecycle
  ├─ Chat orchestration / conversation memory
  ├─ RAG pipeline: rewrite → retrieve → fuse → rerank → context → generate
  ├─ Agent runtime: plan → tool call → validate → execute → observe
  ├─ Evaluation / feedback / trace / audit
  └─ Provider ports: chat / embedding / reranker
             │
  PostgreSQL + pgvector | Redis | RabbitMQ | MinIO
             │
  Qwen / OpenAI-compatible APIs | optional local reranker service
```

## Delivery phases

### P0 — Reproducible baseline and security (first)
- [x] Align Spring configuration with Docker Compose model environment variables.
- [x] Make container port explicit (`SERVER_PORT=8080`) while retaining local default `9002`.
- [x] Require a user-supplied JWT secret in Compose rather than silently using a known development secret.
- [x] Add backend health check and make frontend wait for backend health.
- [x] Add a clean `.env.example`; keep real `.env` out of the deliverable.
- [ ] Rotate any credentials that were ever committed or shared; remove secrets from Git history before publishing.
- [ ] Verify clean clone deployment on a second machine and run full backend/frontend builds.

### P1 — RAG quality (highest technical priority)
- [ ] Introduce a `RetrievalStrategy` abstraction so dense, sparse, and hybrid retrieval are swappable.
- [x] Add PostgreSQL full-text/trigram and Chinese n-gram lexical retrieval using `tsvector`/`tsquery` + `pg_trgm` (not a dedicated BM25 engine).
- [x] Fuse dense and lexical ranked lists using Reciprocal Rank Fusion (RRF, k=60).
- [x] Add optional Cohere-compatible reranker adapter (for example BGE reranker via compatible endpoint).
- [ ] Add metadata filters, per-query topK, score threshold, and document-version filters.
- [ ] Add chunking strategies: fixed-window, recursive/heading-aware, and table-preserving; persist strategy/version in chunk metadata.
- [ ] Add citation verification: every emitted citation must resolve to an authorized retrieved chunk.
- [ ] Add explicit abstention when no evidence passes calibrated thresholds.

### P2 — Evaluation and LLMOps
- [ ] Add versioned golden datasets (JSONL) with query, expected answer, relevant document/chunk IDs, and expected abstention. (A CSV template and synthetic long-document fixture are included; human-labelled gold IDs remain to be filled.)
- [x] Implement Recall@K, MRR and retrieval latency. [ ] Add Precision@K, nDCG@K and Hit@K.
- [x] Add model-as-judge Faithfulness / Answer Relevancy estimates and per-result human review. [ ] Add citation precision/recall.
- [x] Add repeatable Dense-only / Hybrid / Hybrid+Reranker runs and configuration snapshots. [ ] Publish measured dataset results and confidence intervals after running a labelled corpus.
- [x] Persist evaluation runs and compare retrieval modes in the UI.
- [ ] Capture user thumbs-up/down and allow feedback-to-dataset promotion after review.

### P3 — Real streaming and model operations
- [ ] Replace current post-generation character slicing with upstream model streaming (SSE/Flux) and forward actual deltas.
- [ ] Support provider-level timeout, retry/backoff, rate limits, token usage, request IDs, and sanitized error handling.
- [ ] Add model registry for chat/embedding/rerank roles, connection test, default model and per-tenant model policy.
- [ ] Record prompt template version, model ID, temperature, max tokens, latency and token usage per run.

### P4 — Agent runtime (bounded, auditable)
- [x] Implement the first JSON-Schema tool contract (`search_knowledge_base`) with server-side ACL checks. [ ] Generalize to a pluggable registry and per-tool scopes.
- [x] Start with a read-only `search_knowledge_base` tool. [ ] Add deterministic business tools such as `calculate_expense` and `generate_report`.
- [ ] Add state machine: `PENDING → RUNNING → WAITING_TOOL → SUCCEEDED/FAILED/CANCELLED`.
- [x] Add four-round maximum and tool-call audit log. [ ] Add wall-clock/per-tool timeouts, retries and idempotency keys.
- [ ] Add human approval for side-effecting tools; do not let the model directly execute arbitrary shell/SQL/network requests.
- [ ] Add LangGraph-style conditional routing/checkpointing only after the bounded Java tool loop is tested.
- [x] Add an authenticated MCP adapter for `search_knowledge_base` (modern stateless discovery/tools calls plus legacy JSON POST compatibility). [ ] Add resources/prompts/subscriptions if needed.

### P5 — Production readiness
- [ ] Add integration tests with PostgreSQL/pgvector, Redis and RabbitMQ via Testcontainers.
- [ ] Add tenant/ACL negative tests, prompt-injection tests, file validation and upload limits.
- [x] Persist application-level retrieval traces and expose a trace inspection UI. [ ] Add OpenTelemetry traces, metrics and dashboards.
- [ ] Add backup/restore docs, migration rollback strategy, retention policies and data deletion workflow.
- [ ] Add CI: Maven tests, frontend lint/typecheck/build, dependency and secret scanning, Docker build.

## Acceptance criteria

A release is not considered complete because a screen exists. Each feature must have: API contract, authorization check, persistence model/migration if needed, failure behavior, automated tests, observability fields, and operator documentation.

### RAG quality release gate
- Golden dataset has at least 100 reviewed queries across factual lookup, multi-hop, ambiguous, unanswerable, and table/document questions.
- Dense, sparse, hybrid, and hybrid+rerank are evaluated against the same corpus and query set.
- No fabricated metric is permitted. Record exact corpus revision, embedding model, chunking config, topK, reranker, and run timestamp.
- Citation IDs must resolve to retrieved chunks and must pass tenant/ACL authorization.

### Agent safety release gate
- All tool arguments are schema-validated.
- Tool permissions are checked server-side, not inferred from the LLM prompt.
- Side-effecting tools require explicit user confirmation.
- Execution has step, time, and token budgets; every tool call is auditable.

## Suggested repository layout after evolution

```text
backend/src/main/java/com/knowflow/
  ai/provider/             # chat, embedding, reranker adapters
  retrieval/               # dense, sparse, hybrid, fusion, reranking
  evaluation/              # datasets, metrics, experiment runs
  agent/                   # runtime, state, tool registry, approvals
  observability/           # traces, feedback, usage metrics
  ...existing business modules
backend/src/test/           # unit + integration + security tests
frontend/src/features/
  evaluation/ agent/ models/ observability/
docs/                       # ADRs, architecture, threat model, runbooks
samples/evaluation/          # reviewed, synthetic golden datasets
```


## 2.3.0 delivered

- Agent run history with tenant/user-scoped list/detail APIs.
- Persistent ordered model/tool step traces with status and latency.
- Bounded execution budgets (four rounds/eight total tool calls), repeated-query reuse and upfront ACL validation.
- Shared per-user Redis rate limiting for Agent and MCP tool calls.
- MCP query validation and internal error redaction.

## Historical 2.4.0 candidates — mostly delivered in 3.0.0

- Model invocation telemetry and tenant-scoped dashboard.
- Agent execution budget, final-answer review checkpoint and retry.
- MCP Resources / Prompts.
- Evaluation progress, cooperative cancellation, retry and richer ranking metrics.

Remaining items are listed in the 3.0.0 delivery notes below.


## 3.0.0 delivery notes

The 3.0.0 scope now includes tenant-scoped LLMOps telemetry, configurable cost estimates, evaluation progress/cancel/retry, Precision@K and nDCG@K, Agent final-answer review checkpoints, Agent retry and execution time budgets, and MCP Resources/Prompts. Remaining future work: durable mid-tool Agent state restoration (beyond final-answer review checkpoints), MCP subscriptions/notifications, streaming observability, and load/performance tests against production-like corpora.


## 3.0.0 delivered

LLMOps call telemetry, per-operation cost estimate settings, Agent final-answer approval checkpoint/retry/timeout, MCP Resources and Prompts, evaluation progress/cancel/retry, Precision@K and nDCG@K. See `docs/KNOWFLOW_3.0.0.md`.
