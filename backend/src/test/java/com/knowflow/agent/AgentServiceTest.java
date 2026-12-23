package com.knowflow.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.ai.ChatModelProvider;
import com.knowflow.chat.ChatRateLimitService;
import com.knowflow.config.AppProperties;
import com.knowflow.knowledge.KnowledgeBaseService;
import com.knowflow.retrieval.ChunkSearchResult;
import com.knowflow.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgentServiceTest {
    private final UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");

    private AgentService service(ChatModelProvider model, KnowledgeSearchToolService searchTool,
                                 AgentRunMapper runMapper) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        doAnswer(invocation -> {
            AgentRunEntity entity = invocation.getArgument(0);
            entity.setId(101L);
            return null;
        }).when(runMapper).insertRun(any(AgentRunEntity.class));
        return new AgentService(model, searchTool, mock(KnowledgeBaseService.class), runMapper,
                mock(ChatRateLimitService.class), new AppProperties.Ai("mock", "", "", "mock-chat", "mock-embedding", 8),
                new ObjectMapper());
    }

    @AfterEach
    void clearSecurityContext() { SecurityContextHolder.clearContext(); }

    @Test
    void executesOnlyTheDeclaredKnowledgeSearchToolAndPersistsRunSteps() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        when(searchTool.search(eq(user), eq(List.of(11L)), eq("差旅住宿标准")))
                .thenReturn(new KnowledgeSearchToolService.ToolResult("[1] 差旅制度：住宿按标准报销。",
                        List.of(new ChunkSearchResult(1L, 21L, "差旅制度", 2, "住宿标准", "住宿按标准报销。", 0.8, 0.5, 0.03, null)),
                        "HYBRID_RERANKER", 12));

        AtomicInteger calls = new AtomicInteger();
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "fallback"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                if (calls.getAndIncrement() == 0) {
                    assertEquals("search_knowledge_base", tools.getFirst().name());
                    return new Completion(null, List.of(new ToolCall("call-1", "search_knowledge_base",
                            "{\"query\":\"差旅住宿标准\"}")));
                }
                assertTrue(messages.stream().anyMatch(m -> "tool".equals(m.role())));
                return new Completion("根据差旅制度，住宿费用应按制度标准报销。", List.of());
            }
        };

        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "差旅住宿标准是什么？"));

        assertTrue(response.answer().contains("按制度标准报销"));
        assertEquals("SUCCEEDED", response.status());
        assertEquals(1, response.toolExecutions().size());
        assertEquals("SUCCESS", response.toolExecutions().getFirst().status());
        assertEquals(101L, response.runId());
        verify(searchTool).search(user, List.of(11L), "差旅住宿标准");
        verify(runMapper, atLeast(2)).insertStep(any(AgentRunStepEntity.class));
        verify(runMapper).finishRun(argThat(run -> "SUCCEEDED".equals(run.getStatus())
                && run.getToolCallCount() == 1 && run.getAnswer().contains("按制度标准报销")));
    }

    @Test
    void persistsFinalAnswerAsHumanApprovalCheckpointWhenRequested() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "审核草稿"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                return new Completion("请人工复核这份制度答复。", List.of());
            }
        };
        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "生成制度答复", true));
        assertEquals("WAITING_APPROVAL", response.status());
        verify(runMapper).finishRun(argThat(run -> "WAITING_APPROVAL".equals(run.getStatus())
                && Boolean.TRUE.equals(run.getApprovalRequired())
                && run.getCheckpointJson().contains("FINAL_ANSWER_REVIEW")));
    }

    @Test
    void stopsAfterFourToolRoundsInsteadOfExecutingAnUnboundedLoop() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        when(searchTool.search(eq(user), eq(List.of(11L)), anyString()))
                .thenReturn(new KnowledgeSearchToolService.ToolResult("evidence", List.of(), "HYBRID", 1));
        AtomicInteger calls = new AtomicInteger();
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "fallback"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                int call = calls.getAndIncrement();
                return new Completion(null, List.of(new ToolCall("call-" + call, "search_knowledge_base",
                        "{\"query\":\"继续检索" + call + "\"}")));
            }
        };

        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "请持续检索"));

        assertEquals("LIMIT_REACHED", response.status());
        assertEquals(4, response.toolExecutions().size());
        verify(searchTool, times(4)).search(eq(user), eq(List.of(11L)), anyString());
    }

    @Test
    void rejectsKnowledgeBaseIdsInjectedIntoToolArguments() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        AtomicInteger calls = new AtomicInteger();
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "fallback"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                if (calls.getAndIncrement() == 0) {
                    return new Completion(null, List.of(new ToolCall("call-1", "search_knowledge_base",
                            "{\"query\":\"secret\",\"knowledgeBaseIds\":[999]}")));
                }
                return new Completion("没有执行未授权检索。", List.of());
            }
        };

        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "搜索资料"));

        assertTrue(response.answer().contains("没有执行"));
        assertEquals("FAILED", response.toolExecutions().getFirst().status());
        verifyNoInteractions(searchTool);
    }

    @Test
    void reusesRepeatedQueriesInsteadOfCallingRetrievalTwice() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        when(searchTool.search(eq(user), eq(List.of(11L)), eq("差旅标准")))
                .thenReturn(new KnowledgeSearchToolService.ToolResult("证据", List.of(), "HYBRID", 2));
        AtomicInteger calls = new AtomicInteger();
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "fallback"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                if (calls.getAndIncrement() == 0) {
                    return new Completion(null, List.of(new ToolCall("one", "search_knowledge_base", "{\"query\":\"差旅标准\"}")));
                }
                if (calls.get() == 2) {
                    return new Completion(null, List.of(new ToolCall("two", "search_knowledge_base", "{\"query\":\"差旅标准\"}")));
                }
                return new Completion("基于已有证据回答。", List.of());
            }
        };

        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "差旅标准"));

        assertEquals("REUSED", response.toolExecutions().get(1).status());
        verify(searchTool, times(1)).search(user, List.of(11L), "差旅标准");
    }


    @Test
    void enforcesEightExecutedToolCallsAcrossAllRounds() {
        KnowledgeSearchToolService searchTool = mock(KnowledgeSearchToolService.class);
        AgentRunMapper runMapper = mock(AgentRunMapper.class);
        when(searchTool.search(eq(user), eq(List.of(11L)), anyString()))
                .thenReturn(new KnowledgeSearchToolService.ToolResult("evidence", List.of(), "HYBRID", 1));
        AtomicInteger completions = new AtomicInteger();
        ChatModelProvider model = new ChatModelProvider() {
            @Override public String answer(String systemPrompt, String userPrompt) { return "fallback"; }
            @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
                int round = completions.getAndIncrement();
                List<ToolCall> calls = java.util.stream.IntStream.range(0, 4)
                        .mapToObj(index -> new ToolCall("call-" + round + "-" + index,
                                "search_knowledge_base", "{\"query\":\"query-" + round + "-" + index + "\"}"))
                        .toList();
                return new Completion(null, calls);
            }
        };

        AgentDtos.RunResponse response = service(model, searchTool, runMapper)
                .run(user, new AgentDtos.RunRequest(List.of(11L), "持续检索直到触发上限"));

        assertEquals("LIMIT_REACHED", response.status());
        verify(searchTool, times(8)).search(eq(user), eq(List.of(11L)), anyString());
        verify(runMapper).finishRun(argThat(run -> run.getToolCallCount() == 8
                && "LIMIT_REACHED".equals(run.getStatus())));
    }
}
