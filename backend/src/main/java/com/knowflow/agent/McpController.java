package com.knowflow.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.knowflow.config.AppProperties;
import com.knowflow.common.BusinessException;
import com.knowflow.security.SecurityUtils;
import com.knowflow.security.UserPrincipal;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.knowledge.KnowledgeDtos;
import com.knowflow.document.DocumentService;
import com.knowflow.document.DocumentDtos;
import com.knowflow.retrieval.DocumentChunkMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stateless MCP Streamable-HTTP endpoint. Supports modern 2026-07-28 discovery/metadata
 * and legacy 2025-03-26, 2025-06-18 and 2025-11-25 clients. */
@RestController
@RequestMapping("/api/mcp")
public class McpController {
    private static final Logger log = LoggerFactory.getLogger(McpController.class);
    private static final String MODERN_VERSION = "2026-07-28";
    private static final String LEGACY_VERSION = "2025-11-25";
    private static final List<String> LEGACY_VERSIONS = List.of("2025-03-26", "2025-06-18", "2025-11-25");
    private final KnowledgeSearchToolService searchTool;
    private final AppProperties.Cors corsProperties;
    private final KnowledgeBaseService knowledgeBaseService;
    private final DocumentService documentService;
    private final DocumentChunkMapper chunkMapper;

    @Autowired
    public McpController(KnowledgeSearchToolService searchTool, AppProperties.Cors corsProperties,
                         KnowledgeBaseService knowledgeBaseService, DocumentService documentService,
                         DocumentChunkMapper chunkMapper) {
        this.searchTool = searchTool;
        this.corsProperties = corsProperties;
        this.knowledgeBaseService = knowledgeBaseService;
        this.documentService = documentService;
        this.chunkMapper = chunkMapper;
    }

    /** Compatibility constructor for focused controller tests that only exercise tools/call. */
    McpController(KnowledgeSearchToolService searchTool, AppProperties.Cors corsProperties) {
        this(searchTool, corsProperties, null, null, null);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> handle(@RequestBody JsonNode request, @RequestHeader Map<String, String> headers) {
        JsonNode id = request == null ? null : request.get("id");
        if (request == null || !request.isObject() || !"2.0".equals(request.path("jsonrpc").asText())
                || !request.path("method").isTextual() || request.path("method").asText().isBlank()) {
            return badRequest(id, "InvalidRequest: expected a JSON-RPC 2.0 request with a method");
        }

        String method = request.path("method").asText("");
        if (id != null && (id.isNull() || !(id.isTextual() || id.isNumber()))) {
            return badRequest(null, "InvalidRequest: JSON-RPC id must be a string or number");
        }
        JsonNode params = request.path("params");
        String origin = header(headers, "origin");
        if (!origin.isBlank() && !corsProperties.allowedOrigins().contains(origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error(id, -32001, "Origin is not allowed"));
        }

        String headerVersion = header(headers, "mcp-protocol-version");
        String bodyVersion = params.path("_meta").path("io.modelcontextprotocol/protocolVersion").asText("");
        if (!headerVersion.isBlank() && !bodyVersion.isBlank() && !headerVersion.equals(bodyVersion)) {
            return badRequest(id, "HeaderMismatch: MCP-Protocol-Version must match _meta protocolVersion");
        }
        String version = !bodyVersion.isBlank() ? bodyVersion : (!headerVersion.isBlank() ? headerVersion : LEGACY_VERSION);
        boolean modern = MODERN_VERSION.equals(version);

        // The modern stateless protocol removed initialize/initialized and ping.
        // These methods remain available only to legacy handshake clients.
        if (modern && ("initialize".equals(method) || "notifications/initialized".equals(method) || "ping".equals(method))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(id, -32601,
                    "Method not found: " + method + " is not part of MCP 2026-07-28"));
        }
        if (id == null) {
            if (!modern && "notifications/initialized".equals(method)) return ResponseEntity.accepted().build();
            return badRequest(null, "InvalidRequest: request methods require a JSON-RPC id");
        }

        if (modern) {
            String methodHeader = header(headers, "mcp-method");
            if (!method.equals(methodHeader)) return badRequest(id, "HeaderMismatch: Mcp-Method must match JSON-RPC method");
            if (!MODERN_VERSION.equals(headerVersion) || !MODERN_VERSION.equals(bodyVersion)) {
                return badRequest(id, "HeaderMismatch: MCP-Protocol-Version and _meta protocolVersion must both be 2026-07-28");
            }
            JsonNode meta = params.path("_meta");
            if (!meta.path("io.modelcontextprotocol/clientCapabilities").isObject()) {
                return badRequest(id, "InvalidRequest: _meta must include clientCapabilities");
            }
            JsonNode clientInfo = meta.get("io.modelcontextprotocol/clientInfo");
            if (clientInfo != null && !clientInfo.isObject()) {
                return badRequest(id, "InvalidRequest: clientInfo must be an object when provided");
            }
            if ("tools/call".equals(method)) {
                String nameHeader = header(headers, "mcp-name");
                if (!params.path("name").asText("").equals(nameHeader)) {
                    return badRequest(id, "HeaderMismatch: Mcp-Name must match params.name");
                }
            }
        } else if (!LEGACY_VERSIONS.contains(version)) {
            return unsupportedVersion(id, version);
        }

        try {
            Object result = switch (method) {
                case "server/discover" -> {
                    if (!modern) throw new UnknownMcpMethodException("server/discover requires MCP 2026-07-28");
                    yield discoverResult();
                }
                case "initialize" -> initializeResult(params);
                case "ping" -> {
                    if (modern) throw new UnknownMcpMethodException("Method not found: ping was removed in MCP 2026-07-28");
                    yield Map.of();
                }
                case "tools/list" -> Map.of("resultType", "complete", "tools", List.of(AgentToolDefinitions.mcpToolSchema()),
                        "ttlMs", 300000, "cacheScope", "private");
                case "resources/list" -> resourcesList();
                case "resources/read" -> resourcesRead(params);
                case "prompts/list" -> promptsList();
                case "prompts/get" -> promptsGet(params);
                case "tools/call" -> callTool(params);
                default -> throw new UnknownMcpMethodException("Method not found: " + method);
            };
            if (modern) result = withServerInfo(result);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("jsonrpc", "2.0");
            response.put("id", id);
            response.put("result", result);
            return ResponseEntity.ok(response);
        } catch (UnknownMcpMethodException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(id, -32601, ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.ok(error(id, -32602, "Invalid params: " + ex.getMessage()));
        } catch (BusinessException ex) {
            // Do not expose tenant, ACL or persistence details to external MCP clients.
            log.warn("MCP tool rejected. businessCode={}", ex.code());
            return ResponseEntity.ok(error(id, -32000, "Tool execution failed or access was denied"));
        } catch (Exception ex) {
            log.error("MCP request failed. method={}, errorType={}", method, ex.getClass().getSimpleName());
            return ResponseEntity.ok(error(id, -32000, "Internal tool execution error"));
        }
    }

    private Object withServerInfo(Object result) {
        if (!(result instanceof Map<?, ?> map)) return result;
        Map<String, Object> enriched = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (key instanceof String name) enriched.put(name, value);
        });
        enriched.putIfAbsent("_meta", Map.of("io.modelcontextprotocol/serverInfo",
                Map.of("name", "knowflow-mcp", "version", "3.0.0")));
        return enriched;
    }

    private Map<String, Object> discoverResult() {
        return Map.of(
                "resultType", "complete",
                "supportedVersions", List.of(MODERN_VERSION),
                "capabilities", Map.of("tools", Map.of("listChanged", false),
                        "resources", Map.of("subscribe", false, "listChanged", false),
                        "prompts", Map.of("listChanged", false)),
                "_meta", Map.of("io.modelcontextprotocol/serverInfo", Map.of("name", "knowflow-mcp", "version", "3.0.0")),
                "instructions", "KnowFlow exposes ACL-scoped knowledge-base search tools, read-only knowledge-base/document resources, and enterprise policy prompts for the current authenticated user.",
                "ttlMs", 3600000,
                "cacheScope", "private"
        );
    }

    private Map<String, Object> initializeResult(JsonNode params) {
        Map<String, Object> result = new LinkedHashMap<>();
        String requested = params.path("protocolVersion").asText(LEGACY_VERSION);
        result.put("protocolVersion", LEGACY_VERSIONS.contains(requested) ? requested : LEGACY_VERSION);
        result.put("capabilities", Map.of("tools", Map.of("listChanged", false),
                "resources", Map.of("subscribe", false, "listChanged", false),
                "prompts", Map.of("listChanged", false)));
        result.put("serverInfo", Map.of("name", "knowflow-mcp", "version", "3.0.0"));
        return result;
    }

    private Map<String, Object> resourcesList() {
        if (knowledgeBaseService == null || documentService == null) throw new IllegalStateException("MCP resource service unavailable");
        List<Map<String, Object>> resources = new ArrayList<>();
        for (KnowledgeDtos.View kb : knowledgeBaseService.list()) {
            resources.add(Map.of("uri", "knowflow://knowledge-bases/" + kb.id(),
                    "name", kb.name(), "description", kb.description() == null ? "企业知识库目录" : kb.description(),
                    "mimeType", "text/markdown"));
            for (DocumentDtos.View doc : documentService.list(kb.id())) {
                if (!"READY".equalsIgnoreCase(doc.status())) continue;
                resources.add(Map.of("uri", "knowflow://knowledge-bases/" + kb.id() + "/documents/" + doc.id(),
                        "name", doc.name(), "description", "知识库文档资源；读取时返回当前已索引文本块",
                        "mimeType", "text/markdown"));
            }
        }
        return Map.of("resources", resources);
    }

    private Map<String, Object> resourcesRead(JsonNode params) {
        if (knowledgeBaseService == null || documentService == null || chunkMapper == null) {
            throw new IllegalStateException("MCP resource service unavailable");
        }
        String uri = params.path("uri").asText("");
        if (uri.matches("knowflow://knowledge-bases/[0-9]+")) {
            Long kbId = Long.valueOf(uri.substring("knowflow://knowledge-bases/".length()));
            KnowledgeBaseEntityView kb = knowledgeBaseView(kbId);
            List<DocumentDtos.View> docs = documentService.list(kbId);
            StringBuilder text = new StringBuilder("# ").append(kb.name()).append("\n\n")
                    .append(kb.description()).append("\n\n## 已索引文档\n");
            docs.stream().filter(d -> "READY".equalsIgnoreCase(d.status()))
                    .forEach(d -> text.append("- ").append(d.name()).append(" (documentId: ").append(d.id()).append(")\n"));
            return Map.of("contents", List.of(Map.of("uri", uri, "mimeType", "text/markdown", "text", text.toString())));
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("knowflow://knowledge-bases/([0-9]+)/documents/([0-9]+)").matcher(uri);
        if (!matcher.matches()) throw new IllegalArgumentException("Unsupported resource URI");
        Long kbId = Long.valueOf(matcher.group(1));
        Long documentId = Long.valueOf(matcher.group(2));
        knowledgeBaseService.require(kbId);
        DocumentDtos.View doc = documentService.list(kbId).stream().filter(d -> d.id().equals(documentId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Resource not found"));
        if (!"READY".equalsIgnoreCase(doc.status())) throw new IllegalArgumentException("Document is not indexed yet");
        List<DocumentChunkMapper.ResourceChunk> chunks = chunkMapper.listCurrentChunksForResource(SecurityUtils.current().tenantId(), documentId);
        StringBuilder text = new StringBuilder("# ").append(doc.name()).append("\n\n");
        for (DocumentChunkMapper.ResourceChunk chunk : chunks) {
            text.append("## ").append(chunk.heading() == null ? "片段 " + chunk.chunkIndex() : chunk.heading()).append("\n")
                    .append(chunk.content()).append("\n\n");
            if (text.length() > 30000) { text.append("\n[内容已截断，超过 MCP 单次资源读取上限]"); break; }
        }
        return Map.of("contents", List.of(Map.of("uri", uri, "mimeType", "text/markdown", "text", text.toString())));
    }

    private KnowledgeBaseEntityView knowledgeBaseView(Long id) {
        var kb = knowledgeBaseService.require(id);
        return new KnowledgeBaseEntityView(kb.getName(), kb.getDescription());
    }

    private record KnowledgeBaseEntityView(String name, String description) {}

    private Map<String, Object> promptsList() {
        return Map.of("prompts", List.of(
                Map.of("name", "enterprise_policy_qa", "description", "依据企业制度回答问题，必须引用来源并说明证据不足之处"),
                Map.of("name", "compare_policy_rules", "description", "比较不同制度条款，列出差异、适用范围和来源"),
                Map.of("name", "document_briefing", "description", "对指定知识库中的资料进行结构化摘要")));
    }

    private Map<String, Object> promptsGet(JsonNode params) {
        String name = params.path("name").asText("");
        JsonNode args = params.path("arguments");
        String question = args.path("question").asText("请回答用户的问题");
        String scope = args.path("scope").asText("当前用户有权访问的知识库");
        String prompt = switch (name) {
            case "enterprise_policy_qa" -> "你是企业制度助手。仅依据" + scope + "中的资料回答：" + question + "。必须标明来源；证据不足时明确说明，不得编造。";
            case "compare_policy_rules" -> "请基于" + scope + "中的可访问资料比较以下制度问题：" + question + "。按条款、适用对象、生效时间、差异和来源组织结果。不得推测缺失信息。";
            case "document_briefing" -> "请对" + scope + "中的相关资料完成结构化简报：" + question + "。输出摘要、关键事实、风险、待确认事项和引用来源。";
            default -> throw new IllegalArgumentException("Unknown prompt: " + name);
        };
        return Map.of("description", "KnowFlow 企业知识库提示模板", "messages", List.of(
                Map.of("role", "user", "content", Map.of("type", "text", "text", prompt))));
    }

    private Map<String, Object> callTool(JsonNode params) {
        String name = params.path("name").asText("");
        if (!"search_knowledge_base".equals(name)) throw new IllegalArgumentException("Unknown tool: " + name);
        JsonNode args = params.path("arguments");
        if (!args.isObject() || args.size() != 2 || !args.has("query") || !args.path("query").isTextual()
                || !args.has("knowledgeBaseIds")) {
            throw new IllegalArgumentException("arguments must contain only string query and knowledgeBaseIds");
        }
        String query = args.path("query").asText("").trim();
        if (query.isBlank() || query.length() > 2000 || query.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("query must contain 1–2000 characters and no control characters");
        }
        JsonNode ids = args.path("knowledgeBaseIds");
        if (!ids.isArray() || ids.isEmpty() || ids.size() > 10) throw new IllegalArgumentException("knowledgeBaseIds must be an array with 1–10 IDs");
        List<Long> knowledgeBaseIds = new ArrayList<>();
        ids.forEach(node -> {
            if (!node.isIntegralNumber() || node.asLong() <= 0) throw new IllegalArgumentException("knowledgeBaseIds must contain positive integers");
            if (knowledgeBaseIds.contains(node.asLong())) throw new IllegalArgumentException("knowledgeBaseIds must not contain duplicates");
            knowledgeBaseIds.add(node.asLong());
        });
        UserPrincipal user = SecurityUtils.current();
        KnowledgeSearchToolService.ToolResult result = searchTool.search(user, knowledgeBaseIds, query);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("resultType", "complete");
        output.put("content", List.of(Map.of("type", "text", "text", result.text())));
        output.put("isError", false);
        output.put("structuredContent", Map.of("retrievalMode", result.retrievalMode(),
                "resultCount", result.chunks().size(), "durationMs", result.durationMs()));
        return output;
    }

    private ResponseEntity<Map<String, Object>> unsupportedVersion(JsonNode id, String requested) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", -32022);
        error.put("message", "Unsupported protocol version");
        error.put("data", Map.of("supported", List.of(MODERN_VERSION, LEGACY_VERSION,
                "2025-06-18", "2025-03-26"), "requested", requested));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", error);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    private ResponseEntity<Map<String, Object>> badRequest(JsonNode id, String message) {
        return ResponseEntity.badRequest().body(error(id, -32600, message));
    }

    private Map<String, Object> error(JsonNode id, int code, String message) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", Map.of("code", code, "message", message));
        return response;
    }

    private static String header(Map<String, String> headers, String key) {
        return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(key))
                .map(Map.Entry::getValue).findFirst().orElse("");
    }

    private static final class UnknownMcpMethodException extends RuntimeException {
        private UnknownMcpMethodException(String message) { super(message); }
    }
}
