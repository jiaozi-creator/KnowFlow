package com.knowflow.ai;

import com.knowflow.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAiCompatibleEmbeddingProviderTest {
    @Test
    void preservesCompatibleModeVersionPathForEmbeddingEndpoint() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://embed.test/compatible-mode/v1/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andRespond(withSuccess("""
                        {"data":[{"index":0,"embedding":[0.1,0.2,0.3]}]}
                        """, MediaType.APPLICATION_JSON));

        AppProperties.Ai config = new AppProperties.Ai(
                "openai-compatible",
                "https://embed.test/compatible-mode/v1/",
                "test-key",
                "chat-model",
                "text-embedding-v4",
                3
        );
        OpenAiCompatibleEmbeddingProvider provider = new OpenAiCompatibleEmbeddingProvider(config, builder);

        List<float[]> vectors = provider.embed(List.of("KnowFlow test"));

        assertEquals(1, vectors.size());
        assertEquals(3, vectors.getFirst().length);
        assertEquals(0.1f, vectors.getFirst()[0], 0.0001f);
        server.verify();
    }
}
