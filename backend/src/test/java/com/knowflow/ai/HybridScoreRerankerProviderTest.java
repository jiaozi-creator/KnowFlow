package com.knowflow.ai;

import com.knowflow.retrieval.ChunkSearchResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HybridScoreRerankerProviderTest {
    private final HybridScoreRerankerProvider provider = new HybridScoreRerankerProvider();

    @Test
    void fallbackReturnsTopNInHybridScoreOrder() {
        ChunkSearchResult low = chunk(1L, 0.01);
        ChunkSearchResult high = chunk(2L, 0.04);
        ChunkSearchResult middle = chunk(3L, 0.02);

        List<ChunkSearchResult> result = provider.rerank("query", List.of(low, high, middle), 2);

        assertEquals(List.of(2L, 3L), result.stream().map(ChunkSearchResult::chunkId).toList());
    }

    private static ChunkSearchResult chunk(Long id, double hybridScore) {
        return new ChunkSearchResult(id, id, "doc", 1, "heading", "content",
                0.4, 0.2, hybridScore, null);
    }
}
