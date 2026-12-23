package com.knowflow.ai;

import com.knowflow.config.AppProperties;
import com.knowflow.retrieval.ChunkSearchResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import org.springframework.http.HttpMethod;

class CohereCompatibleRerankerProviderTest {
    @Test
    void rerankerReordersCandidatesByProviderRelevanceScore() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://reranker.test/v1/rerank"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"results":[
                          {"index":1,"relevance_score":0.98},
                          {"index":0,"relevance_score":0.22}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        AppProperties.Retrieval config = new AppProperties.Retrieval(
                20, 5, true, "cohere-compatible", "https://reranker.test/v1", "test-key", "rerank-model");
        CohereCompatibleRerankerProvider provider = new CohereCompatibleRerankerProvider(config, builder);
        List<ChunkSearchResult> input = List.of(chunk(11L), chunk(22L));

        List<ChunkSearchResult> output = provider.rerank("query", input, 2);

        assertEquals(List.of(22L, 11L), output.stream().map(ChunkSearchResult::chunkId).toList());
        assertEquals(0.98, output.getFirst().rerankScore(), 1e-9);
        server.verify();
    }

    private static ChunkSearchResult chunk(Long id) {
        return new ChunkSearchResult(id, id, "doc", 1, "heading", "content", 0.5, 0.1, 0.02, null);
    }
}
