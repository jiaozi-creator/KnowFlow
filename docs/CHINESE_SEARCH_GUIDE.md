# Chinese Retrieval Notes

KnowFlow 2.2 keeps PostgreSQL/pgvector as the primary store. It does not silently claim a full Chinese morphological analyzer.

## Query analysis

`ChineseQueryAnalyzer`:

1. applies Unicode NFKC normalization and lower-casing;
2. preserves English identifiers and numeric tokens (for example `RAG`, `Recall@5`, `2.1`);
3. matches configured mixed-language domain phrases using `KNOWFLOW_CHINESE_DICTIONARY`;
4. applies longest-first forward matching for known Chinese domain terms;
5. falls back to overlapping Chinese bigrams/trigrams for unknown spans;
6. passes terms to PostgreSQL lexical retrieval as a delimiter-separated list.

## Lexical score

The lexical candidate query combines PostgreSQL `ts_rank_cd`, `pg_trgm` `similarity`, and a capped bonus for matching analyzed terms. RRF uses rank positions, not raw score addition, to combine dense and lexical lists.

## Known limitations

- This analyzer is intentionally small and dependency-free; maximum-forward matching only segments terms present in its configured dictionary.
- The generated `tsvector` uses PostgreSQL `simple`; Chinese phrase segmentation is supplemented by substring n-gram matching.
- Domain terms must be maintained for specialized corpora.
- Trigram and substring matching can increase false positives; measure Precision@K and MRR as well as Recall@K.

For high-volume Chinese knowledge bases, run a controlled benchmark with a tokenizer-backed sparse engine (such as OpenSearch/Elasticsearch with a Chinese analyzer) before changing the storage layer.

## Long-document retrieval baseline

The current `TextChunker` splits each parsed section at approximately 800 Java characters with 120 characters of overlap. It prefers newline and Chinese full-stop boundaries when a natural boundary is available, and persists section heading/page metadata with every chunk. Markdown parsing preserves nested heading paths (for example `员工制度 > 差旅标准 > 住宿`) so heading-only terms can participate in lexical retrieval and reranking. The lexical query now searches both heading and chunk content, so specialized terms placed in a section heading can contribute to retrieval.

A practical long-document evaluation set should include multiple questions from different sections of the same long PDF/DOCX, including questions near chunk boundaries and questions requiring a heading term plus a body synonym. Label the expected source document, inspect the chunk IDs and page numbers in the retrieval trace, and manually review whether the correct section—not merely another chunk from the same document—was retrieved.

Important metric limitation: the current Recall@K and MRR aggregate at the **document ID** level. They cannot distinguish two different chunks from the same long document. Use trace-level chunk rank inspection and human review for section-level correctness until chunk-level gold labels and metrics are added.

## Suggested Chinese benchmark categories

- Exact policy term: `差旅住宿标准` / `报销标准`.
- Synonym and paraphrase: `酒店费用上限` vs `住宿报销标准`.
- Acronym + Chinese: `RAG 的 Recall@5 怎么计算`.
- Numeric and exception: `超过 800 元是否需要二级审批`.
- Heading-dependent: ask about a policy section whose key term appears in its heading.
- Long-document boundary: ask for a fact near the beginning/end of adjacent chunks.
- Unanswerable: ask for a policy not present in the indexed corpus and verify abstention.


A ready-to-edit question template is available at `samples/evaluation/chinese_rag_benchmark_template.csv`. It covers exact terms, paraphrases, professional terminology, numeric constraints, heading matching, long-document sections, chunk boundaries and unanswerable questions. Expected document IDs must be filled with IDs from the user's own local corpus.

## Included long-document fixture

Upload `samples/evaluation/长文档检索压力测试.md` to a test knowledge base and use CN-013 to CN-015 from the CSV template to test early, middle and late sections. CN-012 targets a multi-condition question likely to span a chunk boundary. The fixture is synthetic, contains no real policy, and should only be used to test retrieval behavior.

The default chunking baseline is explicitly recorded in every evaluation run's configuration snapshot (`chunkSizeChars=800`, `chunkOverlapChars=120`). The snapshot also stores a fingerprint of the current READY document versions and the ordered evaluation cases, so a Dense/Hybrid/Reranker comparison can be rejected as non-comparable when the corpus or test set has changed.

## Heading-aware embeddings and reindexing

Markdown heading paths are persisted as chunk metadata and are prepended to the text sent to the Embedding provider. The stored chunk body remains unchanged; the heading is not duplicated in the displayed source text. This changes the index signature (`parser-v3|chunker-v2|...`). On the first startup after upgrading, existing READY documents with the old signature are marked `NEEDS_REINDEX`; use the document list's reindex action to regenerate vectors. The old chunks are retained until the new indexing transaction commits, but they are excluded from retrieval while the document is marked for reindexing.
