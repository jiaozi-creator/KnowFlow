package com.knowflow.config;

import com.knowflow.ai.CohereCompatibleRerankerProvider;
import com.knowflow.ai.HybridScoreRerankerProvider;
import com.knowflow.ai.RerankerProvider;
import com.knowflow.llmops.LlmCallRecorder;
import com.knowflow.llmops.InstrumentedRerankerProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.Locale;

@Configuration
public class RerankerConfig {
    @Bean
    RerankerProvider rerankerProvider(AppProperties.Retrieval properties, LlmCallRecorder recorder) {
        RerankerProvider delegate = createRerankerProvider(properties);
        return new InstrumentedRerankerProvider(delegate, recorder,
                properties.rerankerProvider(), properties.rerankerModel());
    }

    RerankerProvider rerankerProvider(AppProperties.Retrieval properties) {
        return createRerankerProvider(properties);
    }

    private RerankerProvider createRerankerProvider(AppProperties.Retrieval properties) {
        if (properties.candidateK() < 1 || properties.topK() < 1 || properties.candidateK() < properties.topK()) {
            throw new IllegalStateException("KNOWFLOW_RETRIEVAL_CANDIDATE_K must be >= KNOWFLOW_RETRIEVAL_TOP_K >= 1");
        }
        if (!properties.rerankEnabled()) return new HybridScoreRerankerProvider();
        String provider = properties.rerankerProvider() == null
                ? "" : properties.rerankerProvider().trim().toLowerCase(Locale.ROOT);
        return switch (provider) {
            case "cohere-compatible" -> {
                if (!StringUtils.hasText(properties.rerankerBaseUrl())
                        || !StringUtils.hasText(properties.rerankerApiKey())
                        || !StringUtils.hasText(properties.rerankerModel())) {
                    throw new IllegalStateException("Reranker requires KNOWFLOW_RERANKER_BASE_URL, KNOWFLOW_RERANKER_API_KEY and KNOWFLOW_RERANKER_MODEL");
                }
                yield new CohereCompatibleRerankerProvider(properties);
            }
            case "none", "hybrid" -> new HybridScoreRerankerProvider();
            default -> throw new IllegalStateException("Unsupported reranker provider: " + provider
                    + ". Supported: none, hybrid, cohere-compatible");
        };
    }
}
