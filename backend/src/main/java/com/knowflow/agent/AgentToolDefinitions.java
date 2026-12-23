package com.knowflow.agent;

import com.knowflow.ai.ChatModelProvider;

import java.util.List;
import java.util.Map;

public final class AgentToolDefinitions {
    private AgentToolDefinitions() {}

    public static List<ChatModelProvider.ToolDefinition> openAiTools() {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of("query", Map.of("type", "string", "description", "要在当前已授权知识库中检索的独立问题", "minLength", 1, "maxLength", 4000)),
                "required", List.of("query"),
                "additionalProperties", false
        );
        return List.of(new ChatModelProvider.ToolDefinition("search_knowledge_base",
                "在用户本次明确选择且已通过权限校验的企业知识库中检索证据。不得用此工具访问其他知识库。", schema));
    }

    public static Map<String, Object> mcpToolSchema() {
        return Map.of(
                "name", "search_knowledge_base",
                "description", "Search the current user's authorized KnowFlow knowledge bases. Pass knowledgeBaseIds from the user's selected KBs.",
                "inputSchema", Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "query", Map.of("type", "string", "description", "Search question", "minLength", 1, "maxLength", 4000),
                                "knowledgeBaseIds", Map.of("type", "array", "items", Map.of("type", "integer", "minimum", 1),
                                        "minItems", 1, "maxItems", 10, "description", "Authorized knowledge base IDs selected by the caller")
                        ),
                        "required", List.of("query", "knowledgeBaseIds"),
                        "additionalProperties", false
                )
        );
    }
}
