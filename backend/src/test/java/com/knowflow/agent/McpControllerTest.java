package com.knowflow.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.config.AppProperties;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.knowledge.KnowledgeBaseEntity;
import com.knowflow.document.DocumentService;
import com.knowflow.document.DocumentDtos;
import com.knowflow.retrieval.DocumentChunkMapper;
import com.knowflow.security.UserPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class McpControllerTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
    private final McpController controller = new McpController(
            searchTool, new AppProperties.Cors(List.of("http://localhost:3000")));

    @Test
    void modernToolsListRequiresVersionMetadataAndStandardHeaders() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/list"));

        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        @SuppressWarnings("unchecked") Map<String, Object> result = (Map<String, Object>) body.get("result");
        assertEquals("complete", result.get("resultType"));
        assertEquals("private", result.get("cacheScope"));
        assertTrue(result.containsKey("_meta"));
        assertTrue(((List<?>) result.get("tools")).size() == 1);
    }


    @Test
    void modernDiscoveryReturnsServerCapabilities() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"server/discover","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientInfo":{"name":"test-client","version":"1.0"},
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "server/discover"));

        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        @SuppressWarnings("unchecked") Map<String, Object> result = (Map<String, Object>) body.get("result");
        assertEquals("complete", result.get("resultType"));
        assertEquals(List.of("2026-07-28"), result.get("supportedVersions"));
        assertTrue(result.containsKey("capabilities"));
    }

    @Test
    void modernToolCallUsesAuthenticatedPrincipalAndSelectedKnowledgeBases() throws Exception {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        when(searchTool.search(user, List.of(12L), "差旅住宿标准"))
                .thenReturn(new KnowledgeSearchToolService.ToolResult("住宿标准依据：差旅制度。", List.of(), "HYBRID", 5));
        try {
            JsonNode request = objectMapper.readTree("""
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{
                      "name":"search_knowledge_base",
                      "arguments":{"query":"差旅住宿标准","knowledgeBaseIds":[12]},
                      "_meta":{
                        "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                        "io.modelcontextprotocol/clientInfo":{"name":"test-client","version":"1.0"},
                        "io.modelcontextprotocol/clientCapabilities":{}}}}
                    """);
            var response = controller.handle(request, Map.of(
                    "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/call",
                    "Mcp-Name", "search_knowledge_base"));

            assertEquals(200, response.getStatusCode().value());
            verify(searchTool).search(user, List.of(12L), "差旅住宿标准");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void promptsListAndGetAreAvailableForModernMcpClients() throws Exception {
        JsonNode listRequest = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":11,"method":"prompts/list","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var listResponse = controller.handle(listRequest, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "prompts/list"));
        assertEquals(200, listResponse.getStatusCode().value());

        JsonNode getRequest = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":12,"method":"prompts/get","params":{
                  "name":"enterprise_policy_qa","arguments":{"question":"差旅报销规则"},"_meta":{
                    "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                    "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var getResponse = controller.handle(getRequest, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "prompts/get"));
        assertEquals(200, getResponse.getStatusCode().value());
    }

    @Test
    void resourceReadUsesKnowledgeBaseAclAndReturnsOnlyIndexedCurrentChunks() throws Exception {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        KnowledgeBaseService kbService = mock(KnowledgeBaseService.class);
        DocumentService documentService = mock(DocumentService.class);
        DocumentChunkMapper chunkMapper = mock(DocumentChunkMapper.class);
        KnowledgeBaseEntity kb = new KnowledgeBaseEntity();
        kb.setId(12L); kb.setName("差旅制度库"); kb.setDescription("企业差旅制度");
        when(kbService.require(12L)).thenReturn(kb);
        when(documentService.list(12L)).thenReturn(List.of(new DocumentDtos.View(
                55L, 12L, "差旅管理制度.md", "md", "READY", 88L, null, null)));
        when(chunkMapper.listCurrentChunksForResource(3L, 55L)).thenReturn(List.of(
                new DocumentChunkMapper.ResourceChunk(1L, 0, 1, "住宿标准", "住宿费用应按城市等级执行。")));
        McpController resourceController = new McpController(searchTool,
                new AppProperties.Cors(List.of("http://localhost:3000")), kbService, documentService, chunkMapper);
        try {
            JsonNode request = objectMapper.readTree("""
                    {"jsonrpc":"2.0","id":19,"method":"resources/read","params":{
                      "uri":"knowflow://knowledge-bases/12/documents/55","_meta":{
                        "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities":{}}}}
                    """);
            var response = resourceController.handle(request, Map.of(
                    "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "resources/read"));
            assertEquals(200, response.getStatusCode().value());
            verify(kbService).require(12L);
            verify(chunkMapper).listCurrentChunksForResource(3L, 55L);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void modernProtocolRejectsHeaderMismatch() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientInfo":{"name":"test-client","version":"1.0"},
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/call"));

        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void modernProtocolDoesNotAcceptRemovedInitializeHandshake() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientInfo":{"name":"test-client","version":"1.0"},
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "initialize"));

        assertEquals(404, response.getStatusCode().value());
    }



    @Test
    void modernProtocolRejectsRemovedPingMethod() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"ping","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "ping"));
        assertEquals(404, response.getStatusCode().value());
    }

    @Test
    void unsupportedProtocolVersionReturnsSupportedVersionsData() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{"_meta":{
                  "io.modelcontextprotocol/protocolVersion":"2024-11-05",
                  "io.modelcontextprotocol/clientCapabilities":{}}}}
                """);
        var response = controller.handle(request, Map.of(
                "MCP-Protocol-Version", "2024-11-05", "Mcp-Method", "tools/list"));
        assertEquals(400, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        @SuppressWarnings("unchecked") Map<String, Object> error = (Map<String, Object>) body.get("error");
        assertEquals(-32022, error.get("code"));
        @SuppressWarnings("unchecked") Map<String, Object> data = (Map<String, Object>) error.get("data");
        assertTrue(((List<?>) data.get("supported")).contains("2026-07-28"));
    }

    @Test
    void invalidJsonRpcRequestReturnsNullIdRatherThanAnEmptyString() throws Exception {
        JsonNode request = objectMapper.readTree("{\"jsonrpc\":\"2.0\",\"method\":\"tools/list\"}");
        var response = controller.handle(request, Map.of());

        assertEquals(400, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNull(body.get("id"));
    }


    @Test
    void rejectsNullJsonRpcId() throws Exception {
        JsonNode request = objectMapper.readTree("{\"jsonrpc\":\"2.0\",\"id\":null,\"method\":\"tools/list\"}");
        var response = controller.handle(request, Map.of());
        assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void legacyInitializeHandshakeRemainsAvailable() throws Exception {
        JsonNode request = objectMapper.readTree("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}
                """);
        var response = controller.handle(request, Map.of());

        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        @SuppressWarnings("unchecked") Map<String, Object> result = (Map<String, Object>) body.get("result");
        assertEquals("2025-11-25", result.get("protocolVersion"));
    }


    @Test
    void rejectsOversizedOrControlCharacterQueriesBeforeRetrieval() throws Exception {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        try {
            JsonNode request = objectMapper.readTree("""
                    {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{
                      "name":"search_knowledge_base",
                      "arguments":{"query":"bad\nquery","knowledgeBaseIds":[12]},
                      "_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities":{}}}}
                    """);
            var response = controller.handle(request, Map.of(
                    "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/call",
                    "Mcp-Name", "search_knowledge_base"));
            assertEquals(200, response.getStatusCode().value());
            @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
            @SuppressWarnings("unchecked") Map<String, Object> error = (Map<String, Object>) body.get("error");
            assertEquals(-32602, error.get("code"));
            verifyNoInteractions(searchTool);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void rejectsDuplicateKnowledgeBaseIds() throws Exception {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        try {
            JsonNode request = objectMapper.readTree("""
                    {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{
                      "name":"search_knowledge_base",
                      "arguments":{"query":"差旅制度","knowledgeBaseIds":[12,12]},
                      "_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities":{}}}}
                    """);
            var response = controller.handle(request, Map.of(
                    "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/call",
                    "Mcp-Name", "search_knowledge_base"));
            @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
            @SuppressWarnings("unchecked") Map<String, Object> error = (Map<String, Object>) body.get("error");
            assertEquals(-32602, error.get("code"));
            verifyNoInteractions(searchTool);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void doesNotLeakBusinessExceptionDetailsToMcpClient() throws Exception {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        when(searchTool.search(eq(user), eq(List.of(12L)), eq("private query")))
                .thenThrow(com.knowflow.common.BusinessException.forbidden("private ACL detail must not leak"));
        try {
            JsonNode request = objectMapper.readTree("""
                    {"jsonrpc":"2.0","id":5,"method":"tools/call","params":{
                      "name":"search_knowledge_base",
                      "arguments":{"query":"private query","knowledgeBaseIds":[12]},
                      "_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities":{}}}}
                    """);
            var response = controller.handle(request, Map.of(
                    "MCP-Protocol-Version", "2026-07-28", "Mcp-Method", "tools/call",
                    "Mcp-Name", "search_knowledge_base"));
            @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
            @SuppressWarnings("unchecked") Map<String, Object> error = (Map<String, Object>) body.get("error");
            assertEquals(-32000, error.get("code"));
            assertFalse(error.get("message").toString().contains("private ACL detail"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
