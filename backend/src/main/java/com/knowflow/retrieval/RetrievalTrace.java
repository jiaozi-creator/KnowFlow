package com.knowflow.retrieval;

import java.util.List;

public record RetrievalTrace(
        String query,
        String mode,
        boolean rerankerApplied,
        String rerankerProvider,
        List<Candidate> vectorCandidates,
        List<Candidate> lexicalCandidates,
        List<Candidate> fusedCandidates,
        List<Candidate> rerankedCandidates,
        List<Candidate> finalCandidates,
        Timing timings
) {
    public record Candidate(Long chunkId, Long documentId, String documentName, Integer pageNumber,
                            Integer rank, Double vectorSimilarity, Double lexicalScore,
                            Double hybridScore, Double rerankScore, String excerpt) {}
    public record Timing(long embeddingMs, long vectorSearchMs, long lexicalSearchMs,
                         long fusionMs, long rerankMs, long totalMs) {}
}
