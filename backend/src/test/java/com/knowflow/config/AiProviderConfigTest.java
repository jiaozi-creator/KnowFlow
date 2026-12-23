package com.knowflow.config;

import com.knowflow.ai.ChatModelProvider;
import com.knowflow.ai.EmbeddingProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiProviderConfigTest {
    private final AiProviderConfig config = new AiProviderConfig();

    @Test
    void createsMockProvidersExplicitly() {
        AppProperties.Ai properties = new AppProperties.Ai("mock", "", "", "", "", 384);
        EmbeddingProvider embedding = config.embeddingProvider(properties);
        ChatModelProvider chat = config.chatModelProvider(properties);
        assertNotNull(embedding);
        assertNotNull(chat);
    }

    @Test
    void rejectsUnknownProviderInsteadOfSilentlyFallingBackToMock() {
        AppProperties.Ai properties = new AppProperties.Ai("typo-provider", "", "", "", "", 384);
        assertThrows(IllegalStateException.class, () -> config.embeddingProvider(properties));
        assertThrows(IllegalStateException.class, () -> config.chatModelProvider(properties));
    }

    @Test
    void requiresApiKeyForRemoteProvider() {
        AppProperties.Ai properties = new AppProperties.Ai(
                "openai-compatible", "https://example.com/v1", "", "chat-model", "embedding-model", 1024);
        assertThrows(IllegalStateException.class, () -> config.embeddingProvider(properties));
        assertThrows(IllegalStateException.class, () -> config.chatModelProvider(properties));
    }
}
