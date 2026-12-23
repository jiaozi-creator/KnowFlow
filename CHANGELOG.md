# Changelog

## 3.0.0 — LLMOps & governance

- Added tenant-scoped LLM call telemetry for chat, embedding and reranker operations.
- Added model usage dashboard, provider/estimated token distinction and configurable price estimation.
- Added RAG evaluation progress, cooperative cancellation, retry lineage, Precision@K and nDCG@K.
- Added Agent final-answer approval checkpoint, approve/reject and failed-run retry APIs.
- Added configurable Agent wall-clock budget and HTTP connect/read timeouts.
- Added MCP Resources and Prompts methods with knowledge-base ACL checks.
- Added Flyway V15.

## 2.1.0 — Hybrid Retrieval & RAG Evaluation

- Replaced the dense-only chat retrieval call with a shared hybrid retrieval service.
- Added PostgreSQL full-text and `pg_trgm` lexical retrieval alongside pgvector dense retrieval.
- Added Reciprocal Rank Fusion (RRF) to combine dense and lexical candidate rankings.
- Added an optional Cohere-compatible reranker adapter and deterministic hybrid-order fallback.
- Persisted vector, lexical, RRF and reranker scores with citations; exposed the diagnostics in chat citations.
- Added evaluation datasets, cases, asynchronous runs, per-case results and run configuration snapshots.
- Added Recall@K, MRR, literal keyword coverage and latency metrics with unit tests.
- Added the React RAG Evaluation workspace with run history and per-run details.
- Added document IDs to the document table to support source labeling for evaluation cases.
- Added Flyway migrations V8–V11 for hybrid indexes, evaluation tables, citation diagnostics and evaluation snapshots.

## Known limitations

- PostgreSQL full-text + trigram search is not a dedicated BM25 implementation; Chinese retrieval quality must be benchmarked.
- Keyword coverage is literal matching, not semantic correctness or faithfulness.
- Evaluation cancellation is cooperative and run progress is polled through the run detail API; worker process crash recovery is not implemented.
- The existing chat model provider still uses non-streaming upstream requests; the UI's incremental display is not upstream token streaming.
- Full Maven, frontend, Docker and PostgreSQL integration checks remain to be run in a local environment with dependencies available.

## 2.2.0 — Experiments, observability, Chinese retrieval, judge metrics and Agent/MCP

- Added selectable `DENSE_ONLY`, `HYBRID` and `HYBRID_RERANKER` retrieval experiment modes.
- Added persisted per-query retrieval traces with vector, lexical, RRF, reranker and stage-latency diagnostics.
- Added Chinese query normalization, configurable mixed-language domain terms, longest-forward dictionary matching, CJK bigram/trigram fallback and PostgreSQL lexical scoring.
- Added model-as-judge Faithfulness and Answer Relevancy metrics, plus per-result human 1–5 review.
- Added OpenAI-compatible Function Calling, bounded Agent tool loop and ACL-protected `search_knowledge_base` tool.
- Added stateless MCP tools endpoint with modern 2026-07-28 discovery/headers and legacy 2025-03-26, 2025-06-18 and 2025-11-25 initialize compatibility.
- Added three-way experiment comparison in the Evaluation Center, including an explicit indicator when a remote reranker was actually applied.
- Added transactional CSV bulk import for up to 500 RAG evaluation cases.
- Added corpus-version and evaluation-case SHA-256 fingerprints, chunking/analyzer metadata, and labelled-case counts to run snapshots.
- Hardened MCP 2026-07-28 request validation, modern-only discovery advertisement, removed initialize/ping handling and `UnsupportedProtocolVersionError` negotiation while preserving legacy compatibility.
- Added unit tests for retrieval mode orchestration, Agent tool authorization boundaries, MCP version negotiation, Chinese normalization and UTF-16LE document parsing.
- Preserved nested Markdown heading paths as chunk metadata and included them in embedding input; bumped index signature so existing documents are marked `NEEDS_REINDEX` for a controlled reindex.
- Added a synthetic long-document retrieval fixture and a Chinese policy benchmark template; no retrieval scores are prefilled or fabricated.
- Expanded retrieval observability from raw JSON to stage-by-stage candidate tables with per-stage scores and timings.


## 2.3.0 — Agent execution history, budgets and MCP hardening

- Added tenant/user-scoped persistent Agent runs and ordered execution steps.
- Added Agent run list/detail APIs and execution-history UI with model/tool step timeline.
- Added separate per-user Redis budgets: 10 Agent task starts/minute and 60 Agent/MCP retrieval tool calls/minute.
- Added upfront knowledge-base ACL validation for Agent-selected knowledge bases.
- Added an eight-call total Agent tool budget, duplicate-query result reuse and stricter query argument validation.
- Added durable run status, safe failure metadata, provider/model snapshot, total duration, tool-call count and per-step input/output character counts (not token counts).
- Hardened MCP tool argument validation, rejected duplicate knowledge-base IDs and control characters, and capped query length.
- Sanitized MCP business/internal errors to avoid leaking ACL or persistence details to clients.
- Added tests for Agent run persistence hooks, repeated-query reuse, MCP query validation, rate limiting and error redaction.
- Added Flyway V14 for Agent run history and step trace persistence.
- Added guarded Windows PowerShell start/stop/verification scripts and Makefile test targets.
