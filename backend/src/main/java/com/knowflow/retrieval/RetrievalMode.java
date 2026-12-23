package com.knowflow.retrieval;

import java.util.Locale;

public enum RetrievalMode {
    DENSE_ONLY,
    HYBRID,
    HYBRID_RERANKER;

    public static RetrievalMode parse(String value) {
        if (value == null || value.isBlank()) return HYBRID_RERANKER;
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported retrieval mode: " + value
                    + ". Supported: DENSE_ONLY, HYBRID, HYBRID_RERANKER");
        }
    }
}
