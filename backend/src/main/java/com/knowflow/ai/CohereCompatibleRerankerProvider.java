package com.knowflow.ai;

import com.knowflow.config.AppProperties;
import com.knowflow.retrieval.ChunkSearchResult;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.time.Duration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Supports Cohere-compatible /rerank endpoints (for example SiliconFlow). */
public class CohereCompatibleRerankerProvider implements RerankerProvider {
    private final RestClient client;
    private final String model;

    public CohereCompatibleRerankerProvider(AppProperties.Retrieval properties) {
        this(properties, timeoutBuilder());
    }

    CohereCompatibleRerankerProvider(AppProperties.Retrieval properties, RestClient.Builder builder) {
        this.client = builder.baseUrl(properties.rerankerBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.rerankerApiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                .build();
        this.model = properties.rerankerModel();
    }

    private static RestClient.Builder timeoutBuilder() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(10));
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        return RestClient.builder().requestFactory(requestFactory);
    }

    @Override
    public List<ChunkSearchResult> rerank(String query, List<ChunkSearchResult> candidates, int topN) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        var documents = candidates.stream().map(c -> {
            String title = c.documentName() == null ? "" : c.documentName();
            String heading = c.heading() == null ? "" : c.heading();
            return "Document: " + title + "\nSection: " + heading + "\n" + c.content();
        }).toList();
        RerankResponse response = client.post().uri("rerank")
                .body(new RerankRequest(model, query, documents, Math.min(topN, documents.size()), false))
                .retrieve().body(RerankResponse.class);
        if (response == null || response.results() == null) {
            throw new IllegalStateException("Reranker API returned an empty response");
        }
        List<IndexedScore> valid = new ArrayList<>();
        for (RerankResult result : response.results()) {
            if (result.index() != null && result.index() >= 0 && result.index() < candidates.size()
                    && result.relevanceScore() != null) {
                valid.add(new IndexedScore(result.index(), result.relevanceScore()));
            }
        }
        return valid.stream()
                .sorted(Comparator.comparing(IndexedScore::score).reversed())
                .limit(topN)
                .map(item -> candidates.get(item.index()).withRerankScore(item.score()))
                .toList();
    }

    private record RerankRequest(String model, String query, List<String> documents,
                                 @JsonProperty("top_n") Integer topN,
                                 @JsonProperty("return_documents") Boolean returnDocuments) {}
    private record RerankResponse(List<RerankResult> results) {}
    private record RerankResult(Integer index,
                                @JsonProperty("relevance_score") Double relevanceScore) {}
    private record IndexedScore(int index, double score) {}
}
