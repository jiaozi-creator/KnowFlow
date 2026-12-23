package com.knowflow.retrieval;

import com.knowflow.ai.EmbeddingProvider;
import com.knowflow.ai.RerankerProvider;
import com.knowflow.config.AppProperties;
import com.knowflow.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Shared, instrumented retrieval pipeline used by chat, experiments and Agent tools. */
@Service
public class RagRetrievalService {
    private static final Logger log = LoggerFactory.getLogger(RagRetrievalService.class);
    private static final int EXCERPT_LIMIT = 360;

    private final DocumentChunkMapper chunkMapper;
    private final EmbeddingProvider embeddingProvider;
    private final RerankerProvider rerankerProvider;
    private final AppProperties.Retrieval properties;
    private final ChineseQueryAnalyzer queryAnalyzer;

    public RagRetrievalService(DocumentChunkMapper chunkMapper,
                               EmbeddingProvider embeddingProvider,
                               RerankerProvider rerankerProvider,
                               AppProperties.Retrieval properties,
                               ChineseQueryAnalyzer queryAnalyzer) {
        this.chunkMapper = chunkMapper;
        this.embeddingProvider = embeddingProvider;
        this.rerankerProvider = rerankerProvider;
        this.properties = properties;
        this.queryAnalyzer = queryAnalyzer;
        if (properties.topK() < 1 || properties.candidateK() < properties.topK()) {
            throw new IllegalStateException("KNOWFLOW_RETRIEVAL_CANDIDATE_K must be >= KNOWFLOW_RETRIEVAL_TOP_K >= 1");
        }
    }

    /** Backward-compatible entry point used by older callers. */
    public List<ChunkSearchResult> retrieve(UserPrincipal user, List<Long> knowledgeBaseIds, String query) {
        RetrievalMode mode = properties.rerankEnabled() ? RetrievalMode.HYBRID_RERANKER : RetrievalMode.HYBRID;
        return retrieveDetailed(user, knowledgeBaseIds, query, mode).results();
    }

    public RetrievalExecution retrieveDetailed(UserPrincipal user, List<Long> knowledgeBaseIds,
                                               String query, RetrievalMode mode) {
        long totalStarted = System.nanoTime();
        if (query == null || query.isBlank() || knowledgeBaseIds == null || knowledgeBaseIds.isEmpty()) {
            RetrievalTrace empty = new RetrievalTrace(query, mode.name(), false, "none",
                    List.of(), List.of(), List.of(), List.of(), List.of(), new RetrievalTrace.Timing(0, 0, 0, 0, 0, 0));
            return new RetrievalExecution(List.of(), empty);
        }

        long embeddingStarted = System.nanoTime();
        float[] vector = embeddingProvider.embed(List.of(query)).getFirst();
        long embeddingMs = elapsedMs(embeddingStarted);
        String pgVector = VectorUtils.toPgVector(vector);
        String kbIds = VectorUtils.toPgBigintArray(knowledgeBaseIds);
        int candidateK = Math.max(properties.candidateK(), properties.topK());

        long vectorStarted = System.nanoTime();
        List<ChunkSearchResult> vectorCandidates = chunkMapper.denseSearch(
                user.tenantId(), user.userId(), user.role(), kbIds, pgVector, candidateK);
        long vectorMs = elapsedMs(vectorStarted);

        List<ChunkSearchResult> lexicalCandidates = List.of();
        long lexicalMs = 0;
        if (mode != RetrievalMode.DENSE_ONLY) {
            long lexicalStarted = System.nanoTime();
            lexicalCandidates = chunkMapper.lexicalSearch(
                    user.tenantId(), user.userId(), user.role(), kbIds,
                    query, queryAnalyzer.toSqlTerms(query), candidateK);
            lexicalMs = elapsedMs(lexicalStarted);
        }

        long fusionStarted = System.nanoTime();
        List<ChunkSearchResult> fused = mode == RetrievalMode.DENSE_ONLY
                ? List.of()
                : ReciprocalRankFusion.fuse(vectorCandidates, lexicalCandidates, candidateK,
                        ReciprocalRankFusion.DEFAULT_K);
        long fusionMs = elapsedMs(fusionStarted);

        List<ChunkSearchResult> finalResults = mode == RetrievalMode.DENSE_ONLY
                ? vectorCandidates.stream().limit(properties.topK()).toList()
                : fused.stream().limit(properties.topK()).toList();
        long rerankMs = 0;
        boolean rerankerApplied = false;
        String rerankerName = "none";
        boolean remoteRerankerConfigured = properties.rerankEnabled()
                && properties.rerankerProvider() != null
                && properties.rerankerProvider().equalsIgnoreCase("cohere-compatible");
        if (mode == RetrievalMode.HYBRID_RERANKER && remoteRerankerConfigured && !fused.isEmpty()) {
            long rerankStarted = System.nanoTime();
            try {
                List<ChunkSearchResult> reranked = rerankerProvider.rerank(query, fused, properties.topK());
                if (reranked != null && !reranked.isEmpty()) {
                    finalResults = reranked;
                    rerankerApplied = true;
                    rerankerName = properties.rerankerProvider();
                } else {
                    log.warn("Reranker returned no candidates; using RRF order");
                }
            } catch (Exception ex) {
                log.warn("Reranker failed; using RRF order: {}", ex.getMessage());
            } finally {
                rerankMs = elapsedMs(rerankStarted);
            }
        }

        RetrievalTrace trace = new RetrievalTrace(
                query,
                mode.name(),
                rerankerApplied,
                rerankerName,
                toTrace(vectorCandidates),
                toTrace(lexicalCandidates),
                toTrace(fused),
                rerankerApplied ? toTrace(finalResults) : List.of(),
                toTrace(finalResults),
                new RetrievalTrace.Timing(embeddingMs, vectorMs, lexicalMs, fusionMs, rerankMs,
                        elapsedMs(totalStarted))
        );
        return new RetrievalExecution(finalResults, trace);
    }

    private static List<RetrievalTrace.Candidate> toTrace(List<ChunkSearchResult> rows) {
        List<RetrievalTrace.Candidate> result = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            ChunkSearchResult c = rows.get(i);
            String excerpt = c.content() == null ? "" : c.content().substring(0, Math.min(EXCERPT_LIMIT, c.content().length()));
            result.add(new RetrievalTrace.Candidate(c.chunkId(), c.documentId(), c.documentName(), c.pageNumber(),
                    i + 1, c.similarity(), c.lexicalScore(), c.hybridScore(), c.rerankScore(), excerpt));
        }
        return result;
    }

    private static long elapsedMs(long started) { return (System.nanoTime() - started) / 1_000_000; }

}
