package com.knowflow.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReciprocalRankFusionTest {
    @Test
    void promotesDocumentsRankedByBothRetrievers() {
        ChunkSearchResult a = chunk(1, 0.9, 0.0);
        ChunkSearchResult b = chunk(2, 0.8, 0.0);
        ChunkSearchResult c = chunk(3, 0.0, 0.9);
        List<ChunkSearchResult> fused = ReciprocalRankFusion.fuse(List.of(a, b), List.of(c, a), 3, 60);
        assertEquals(1L, fused.getFirst().chunkId());
        assertEquals(3, fused.size());
        assertTrue(fused.getFirst().hybridScore() > fused.get(1).hybridScore());
    }

    private static ChunkSearchResult chunk(long id, double vector, double lexical) {
        return new ChunkSearchResult(id, id, "doc-" + id, 1, null, "text", vector, lexical, 0.0, null);
    }
}
