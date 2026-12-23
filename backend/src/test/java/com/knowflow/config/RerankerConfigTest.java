package com.knowflow.config;

import com.knowflow.ai.HybridScoreRerankerProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RerankerConfigTest {
    private final RerankerConfig config = new RerankerConfig();

    @Test
    void defaultsToHybridOrderingWithoutExternalCredentials() {
        var properties = new AppProperties.Retrieval(30, 6, false, "none", "", "", "");
        assertInstanceOf(HybridScoreRerankerProvider.class, config.rerankerProvider(properties));
    }

    @Test
    void rejectsInvalidCandidateAndTopK() {
        var properties = new AppProperties.Retrieval(4, 6, false, "none", "", "", "");
        assertThrows(IllegalStateException.class, () -> config.rerankerProvider(properties));
    }

    @Test
    void requiresCredentialsWhenRemoteRerankerIsEnabled() {
        var properties = new AppProperties.Retrieval(30, 6, true,
                "cohere-compatible", "https://example.com/v1", "", "reranker");
        assertThrows(IllegalStateException.class, () -> config.rerankerProvider(properties));
    }
}
