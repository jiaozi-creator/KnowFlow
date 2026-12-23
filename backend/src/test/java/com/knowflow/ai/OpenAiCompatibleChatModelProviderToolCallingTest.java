package com.knowflow.ai;

import com.knowflow.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class OpenAiCompatibleChatModelProviderToolCallingTest {
    @Test
    void parsesNativeFunctionCallResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://chat.test/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":null,"tool_calls":[
                          {"id":"call_1","type":"function","function":{"name":"search_knowledge_base","arguments":"{\\\"query\\\":\\\"travel policy\\\"}"}}
                        ]}}]}
                        """, MediaType.APPLICATION_JSON));

        AppProperties.Ai config = new AppProperties.Ai("openai-compatible", "https://chat.test/v1",
                "test-key", "test-model", "embed-model", 1024);
        OpenAiCompatibleChatModelProvider provider = new OpenAiCompatibleChatModelProvider(config, builder);
        ChatModelProvider.Completion result = provider.complete(
                List.of(ChatModelProvider.ChatMessage.system("system"), ChatModelProvider.ChatMessage.user("find policy")),
                List.of(new ChatModelProvider.ToolDefinition("search_knowledge_base", "search", Map.of("type", "object"))));

        assertEquals("search_knowledge_base", result.toolCalls().getFirst().name());
        assertEquals("{\"query\":\"travel policy\"}", result.toolCalls().getFirst().arguments());
        server.verify();
    }

    @Test
    void reportsUpstreamStatusAndBodyForModelEndpointFailures() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://chat.test/compatible-mode/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .body("{\"message\":\"model endpoint not found\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        AppProperties.Ai config = new AppProperties.Ai(
                "openai-compatible",
                "https://chat.test/compatible-mode/v1/",
                "test-key",
                "test-model",
                "embed-model",
                1024
        );
        OpenAiCompatibleChatModelProvider provider = new OpenAiCompatibleChatModelProvider(config, builder);

        IllegalStateException error = assertThrows(IllegalStateException.class, () ->
                provider.complete(
                        List.of(ChatModelProvider.ChatMessage.user("hello")),
                        List.of()
                ));

        assertTrue(error.getMessage().contains("HTTP 404"));
        assertTrue(error.getMessage().contains("model endpoint not found"));
        assertTrue(error.getMessage().contains("/compatible-mode/v1/chat/completions"));
        server.verify();
    }

}
