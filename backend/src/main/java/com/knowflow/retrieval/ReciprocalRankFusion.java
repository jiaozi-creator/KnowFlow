package com.knowflow.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Deterministic RRF implementation shared by the retrieval pipeline and tests. */
public final class ReciprocalRankFusion {
    private ReciprocalRankFusion() {}
    public static final int DEFAULT_K = 60;

    public static List<ChunkSearchResult> fuse(List<ChunkSearchResult> dense, List<ChunkSearchResult> lexical,
                                               int limit, int rrfK) {
        Map<Long, Candidate> merged = new LinkedHashMap<>();
        addRanked(merged, dense, true, rrfK);
        addRanked(merged, lexical, false, rrfK);
        return merged.values().stream()
                .sorted(Comparator.comparingDouble((Candidate c) -> c.score).reversed())
                .limit(limit)
                .map(Candidate::toResult)
                .toList();
    }

    private static void addRanked(Map<Long, Candidate> merged, List<ChunkSearchResult> rows, boolean vector, int k) {
        if (rows == null) return;
        for (int i = 0; i < rows.size(); i++) {
            ChunkSearchResult row = rows.get(i);
            Candidate candidate = merged.computeIfAbsent(row.chunkId(), ignored -> new Candidate(row));
            if (vector) candidate.vectorSimilarity = row.similarity() == null ? 0 : row.similarity();
            else candidate.lexicalScore = row.lexicalScore() == null ? 0 : row.lexicalScore();
            candidate.score += 1.0 / (k + i + 1);
        }
    }

    private static final class Candidate {
        private final ChunkSearchResult source;
        private double vectorSimilarity;
        private double lexicalScore;
        private double score;
        private Candidate(ChunkSearchResult source) { this.source = source; }
        private ChunkSearchResult toResult() {
            return new ChunkSearchResult(source.chunkId(), source.documentId(), source.documentName(), source.pageNumber(),
                    source.heading(), source.content(), vectorSimilarity, lexicalScore, score, null);
        }
    }
}
