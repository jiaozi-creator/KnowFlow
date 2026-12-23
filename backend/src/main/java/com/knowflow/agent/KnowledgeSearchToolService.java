package com.knowflow.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.common.BusinessException;
import com.knowflow.chat.ChatRateLimitService;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.retrieval.ChunkSearchResult;
import com.knowflow.retrieval.RagRetrievalService;
import com.knowflow.retrieval.RetrievalExecution;
import com.knowflow.retrieval.RetrievalMode;
import com.knowflow.retrieval.RetrievalTraceService;
import com.knowflow.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

@Service
public class KnowledgeSearchToolService {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeSearchToolService.class);
    private final KnowledgeBaseService knowledgeBaseService;
    private final RagRetrievalService retrievalService;
    private final RetrievalTraceService traceService;
    private final AgentToolAuditMapper auditMapper;
    private final ObjectMapper objectMapper;
    private final ChatRateLimitService rateLimitService;

    public KnowledgeSearchToolService(KnowledgeBaseService knowledgeBaseService, RagRetrievalService retrievalService,
                                      RetrievalTraceService traceService, AgentToolAuditMapper auditMapper,
                                      ObjectMapper objectMapper, ChatRateLimitService rateLimitService) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.retrievalService = retrievalService;
        this.traceService = traceService;
        this.auditMapper = auditMapper;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
    }

    public ToolResult search(UserPrincipal user, List<Long> knowledgeBaseIds, String query) {
        if (knowledgeBaseIds == null || knowledgeBaseIds.isEmpty()) throw BusinessException.badRequest("Agent 至少需要选择一个知识库");
        if (query == null || query.isBlank()) throw BusinessException.badRequest("search_knowledge_base.query 不能为空");
        if (query.length() > 4000) throw BusinessException.badRequest("search_knowledge_base.query 最多 4000 个字符");
        if (knowledgeBaseIds.size() > 10) throw BusinessException.badRequest("一次最多选择 10 个知识库");
        if (knowledgeBaseIds.size() != knowledgeBaseIds.stream().distinct().count()) {
            throw BusinessException.badRequest("知识库 ID 不能重复");
        }
        List<Long> allowedIds = knowledgeBaseIds.stream().distinct().toList();
        rateLimitService.checkToolCall(user.tenantId(), user.userId());
        allowedIds.forEach(knowledgeBaseService::require);
        long started = System.nanoTime();
        RetrievalExecution execution;
        String output;
        try {
            execution = retrievalService.retrieveDetailed(user, allowedIds, query, RetrievalMode.HYBRID_RERANKER);
            try { traceService.save(user, null, null, execution.trace()); }
            catch (Exception traceError) { log.warn("Unable to persist Agent retrieval trace: {}", traceError.getMessage()); }
            output = format(execution.results());
            if (output.isBlank()) output = "知识库中没有检索到与该问题直接相关的资料。请明确告知用户当前没有找到足够证据，不要编造。";
        } catch (RuntimeException ex) {
            long duration = (System.nanoTime() - started) / 1_000_000;
            audit(user, allowedIds, query, "", "FAILED", duration);
            throw ex;
        }
        long duration = (System.nanoTime() - started) / 1_000_000;
        audit(user, allowedIds, query, output, "SUCCESS", duration);
        return new ToolResult(output, execution.results(), execution.trace().mode(), duration);
    }

    private void audit(UserPrincipal user, List<Long> knowledgeBaseIds, String query,
                       String output, String status, long duration) {
        try {
            auditMapper.insert(user.tenantId(), user.userId(), "search_knowledge_base",
                    json(Map.of("knowledgeBaseIds", knowledgeBaseIds, "query", query)),
                    truncate(output, 1500), status, duration);
        } catch (Exception ignored) {
            // Audit persistence must not mask the tool result.
        }
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JsonProcessingException ex) { return "{}"; }
    }

    private static String format(List<ChunkSearchResult> chunks) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            ChunkSearchResult chunk = chunks.get(i);
            out.append('[').append(i + 1).append("] ").append(chunk.documentName())
                    .append(" (documentId=").append(chunk.documentId())
                    .append(", chunkId=").append(chunk.chunkId());
            if (chunk.pageNumber() != null) out.append(", page=").append(chunk.pageNumber());
            out.append(", vector=").append(chunk.similarity())
                    .append(", lexical=").append(chunk.lexicalScore())
                    .append(", rrf=").append(chunk.hybridScore());
            if (chunk.rerankScore() != null) out.append(", rerank=").append(chunk.rerankScore());
            out.append(")\n").append(chunk.content()).append("\n\n");
        }
        return out.toString();
    }
    private static String truncate(String value, int max) { return value == null ? "" : value.substring(0, Math.min(value.length(), max)); }

    public record ToolResult(String text, List<ChunkSearchResult> chunks, String retrievalMode, long durationMs) {}
}
