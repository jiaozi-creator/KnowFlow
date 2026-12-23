# KnowFlow 2.2 — Retrieval Experiments & RAG Evaluation

## Experiment modes

The evaluation runner accepts one of three retrieval modes:

- `DENSE_ONLY`: query embedding + pgvector cosine retrieval. No lexical query and no reranker.
- `HYBRID`: dense retrieval + PostgreSQL lexical retrieval + Reciprocal Rank Fusion (RRF).
- `HYBRID_RERANKER`: Hybrid + an external Cohere-compatible reranker when `KNOWFLOW_RERANK_ENABLED=true` and `KNOWFLOW_RERANKER_PROVIDER=cohere-compatible`.

If the reranker is not configured, `HYBRID_RERANKER` falls back to the hybrid order and the trace records `rerankerApplied=false`. Do not report this run as a reranker experiment.

## Run a fair comparison

1. Upload a stable corpus to one knowledge base and wait until all documents are `READY`.
2. Create one evaluation dataset and keep it unchanged during the comparison.
3. Add questions with expected source document IDs. Recall@K and MRR are not meaningful without expected source labels.
4. Run the three modes from the Evaluation Center, or call the endpoint three times:

```http
POST /api/evaluations/datasets/{datasetId}/runs
Content-Type: application/json
Authorization: Bearer <access-token>

{"mode":"DENSE_ONLY"}
```

Repeat with `HYBRID` and `HYBRID_RERANKER`.

5. Compare `recallAtK`, `mrr`, `averageRetrievalLatencyMs`, and `averageLatencyMs`.
6. Keep model, embedding model, dimensions, corpus, test set, topK and candidateK constant. Compare runs with the saved `configSnapshot`.

`averageRetrievalLatencyMs` isolates retrieval time. `averageLatencyMs` is end-to-end per-case time including answer generation and optional model-as-judge calls.

## Metrics

- Recall@K: fraction of human-labelled expected source documents present among retrieved document IDs.
- MRR: reciprocal rank of the first expected source document.
- Faithfulness: model-as-judge score in [0,1] for whether answer claims are supported by retrieved context.
- Answer Relevancy: model-as-judge score in [0,1] for whether the answer addresses the question.
- Keyword coverage: case-insensitive literal keyword coverage; not a semantic metric.
- Human score: optional per-result 1–5 review with a comment.

LLM judge scores are heuristic and model-dependent. Calibrate them against human scores; do not use them as ground truth. Set `KNOWFLOW_EVALUATION_LLM_JUDGE_ENABLED=false` to disable the two additional judge calls per successful case.

## Retrieval trace

Each chat, Agent search and evaluation query records a trace containing:

- vector candidate IDs, ranks and cosine similarity;
- lexical candidate IDs, ranks and lexical score;
- RRF candidate order and fusion score;
- reranked candidate order and reranker score when the remote reranker actually ran;
- final candidate order;
- embedding, vector, lexical, fusion, rerank and total retrieval timings.

`GET /api/retrieval/traces?limit=100` returns the current user's recent traces. The UI is available at `/app/observability`. Trace excerpts are truncated; the source chunk content remains in the document store.

## Chinese retrieval baseline

`ChineseQueryAnalyzer` performs Unicode NFKC normalization, preserves Latin identifiers and numbers, matches mixed-language domain phrases, uses longest-forward matching for configured Chinese domain terms, and falls back to overlapping bigram/trigram terms for unknown spans. PostgreSQL lexical retrieval combines `ts_rank_cd`, `pg_trgm` similarity and substring matches for those terms.

Configure additional domain terms through `KNOWFLOW_CHINESE_DICTIONARY`, comma-separated. This is a lightweight baseline, not a full Chinese tokenizer. For larger corpora, benchmark Jieba/IK/OpenSearch or Elasticsearch analyzers against the same labelled test set before migrating.

## Manual review API

```http
PATCH /api/evaluations/runs/{runId}/results/{resultId}/review
Content-Type: application/json
Authorization: Bearer <access-token>

{"score":4,"comment":"引用基本正确，但漏掉了特殊审批条件。"}
```

Score must be an integer from 1 to 5. Only the run creator can review its results.

## Reproducibility and Chinese fixtures

Each run's `configSnapshot` records:

- retrieval mode, model/provider identifiers, embedding dimensions, candidateK/topK and reranker configuration;
- parser/chunker/embedding index signature, chunk size/overlap and Chinese analyzer version;
- a corpus/access fingerprint covering READY document versions and checksums, knowledge-base visibility, department/member ACL rules and tenant membership;
- a SHA-256 fingerprint of the ordered evaluation cases and the number of source/keyword-labelled cases.

Runs should only be compared as a controlled experiment when corpus and case fingerprints match. The UI's three-way comparison also reports whether at least one case actually applied the remote reranker, based on `rerankerApplied` in its retrieval trace.

The sample corpus includes `samples/evaluation/长文档检索压力测试.md`, a synthetic test-only document with evidence in early, middle and late sections. It is deliberately labelled as synthetic and must not be treated as an actual company policy. The CSV benchmark template contains questions based on the sample policy documents and the long-document fixture. Fill in the expected document IDs after uploading the corpus to the local instance.

The worker checks the corpus and case fingerprints again before marking a run complete. If either changed while the asynchronous run was in progress, it marks the run `FAILED` with an explicit comparability warning. Per-case rows already produced are retained for diagnosis, but that run must not be used as a controlled comparison.

## Importing a benchmark CSV

The Evaluation Center supports importing up to 500 cases at once via `导入 CSV 测试集`; the browser importer detects UTF-8, UTF-16LE/BE and falls back to GB18030 for common Chinese Windows CSV exports. The CSV must contain a `question` header; optional headers are `expected_answer`, `expected_document_ids` and `expected_keywords`. Document IDs may be separated by commas or semicolons; keywords may be separated by commas or semicolons. Bulk import is transactional: if a labelled document ID does not belong to the dataset's knowledge base, the import is rejected rather than partially inserting cases.
