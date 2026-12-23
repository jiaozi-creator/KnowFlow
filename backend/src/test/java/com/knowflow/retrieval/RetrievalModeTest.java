package com.knowflow.retrieval;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RetrievalModeTest {
    @Test void parsesSupportedModes() {
        assertEquals(RetrievalMode.DENSE_ONLY, RetrievalMode.parse("dense_only"));
        assertEquals(RetrievalMode.HYBRID, RetrievalMode.parse("HYBRID"));
        assertEquals(RetrievalMode.HYBRID_RERANKER, RetrievalMode.parse(null));
    }
    @Test void rejectsUnknownModes() {
        assertThrows(IllegalArgumentException.class, () -> RetrievalMode.parse("BM25"));
    }
}
