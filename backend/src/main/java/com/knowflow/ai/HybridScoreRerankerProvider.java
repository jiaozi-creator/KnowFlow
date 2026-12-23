package com.knowflow.ai;

import com.knowflow.retrieval.ChunkSearchResult;

import java.util.Comparator;
import java.util.List;

/** Deterministic fallback: preserves the hybrid-retrieval ordering. */
public class HybridScoreRerankerProvider implements RerankerProvider {
    @Override
    public List<ChunkSearchResult> rerank(String query, List<ChunkSearchResult> candidates, int topN) {
        return candidates.stream()
                .sorted(Comparator.comparing(ChunkSearchResult::hybridScore,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(topN)
                .toList();
    }
}
