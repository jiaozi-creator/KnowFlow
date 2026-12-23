package com.knowflow.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.chat.ChatRateLimitService;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.retrieval.RagRetrievalService;
import com.knowflow.retrieval.RetrievalExecution;
import com.knowflow.retrieval.RetrievalMode;
import com.knowflow.retrieval.RetrievalTrace;
import com.knowflow.retrieval.RetrievalTraceService;
import com.knowflow.security.UserPrincipal;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KnowledgeSearchToolServiceTest {
    @Test
    void appliesUserRateLimitBeforeRetrieval() {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        KnowledgeBaseService knowledgeBases = mock(KnowledgeBaseService.class);
        RagRetrievalService retrieval = mock(RagRetrievalService.class);
        RetrievalTraceService traces = mock(RetrievalTraceService.class);
        AgentToolAuditMapper audit = mock(AgentToolAuditMapper.class);
        ChatRateLimitService rateLimit = mock(ChatRateLimitService.class);
        RetrievalTrace trace = new RetrievalTrace("差旅标准", "HYBRID_RERANKER", false, "none",
                List.of(), List.of(), List.of(), List.of(), List.of(), new RetrievalTrace.Timing(1, 1, 1, 1, 0, 4));
        when(retrieval.retrieveDetailed(user, List.of(12L), "差旅标准", RetrievalMode.HYBRID_RERANKER))
                .thenReturn(new RetrievalExecution(List.of(), trace));
        KnowledgeSearchToolService service = new KnowledgeSearchToolService(knowledgeBases, retrieval, traces,
                audit, new ObjectMapper(), rateLimit);

        KnowledgeSearchToolService.ToolResult result = service.search(user, List.of(12L), "差旅标准");

        assertEquals("HYBRID_RERANKER", result.retrievalMode());
        verify(rateLimit).checkToolCall(3L, 7L);
        verify(knowledgeBases).require(12L);
        verify(retrieval).retrieveDetailed(user, List.of(12L), "差旅标准", RetrievalMode.HYBRID_RERANKER);
    }

    @Test
    void rejectsDuplicateKnowledgeBaseIdsBeforeRetrieval() {
        UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");
        KnowledgeBaseService knowledgeBases = mock(KnowledgeBaseService.class);
        RagRetrievalService retrieval = mock(RagRetrievalService.class);
        ChatRateLimitService rateLimit = mock(ChatRateLimitService.class);
        KnowledgeSearchToolService service = new KnowledgeSearchToolService(knowledgeBases, retrieval,
                mock(RetrievalTraceService.class), mock(AgentToolAuditMapper.class), new ObjectMapper(), rateLimit);

        assertThrows(com.knowflow.common.BusinessException.class,
                () -> service.search(user, List.of(12L, 12L), "差旅标准"));
        verifyNoInteractions(rateLimit, retrieval);
    }
}
