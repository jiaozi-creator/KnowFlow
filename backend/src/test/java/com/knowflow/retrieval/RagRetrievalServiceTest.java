package com.knowflow.retrieval;

import com.knowflow.ai.EmbeddingProvider;
import com.knowflow.ai.RerankerProvider;
import com.knowflow.config.AppProperties;
import com.knowflow.security.UserPrincipal;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RagRetrievalServiceTest {
    private final UserPrincipal user = new UserPrincipal(7L, 3L, "user@example.com", "MEMBER");

    @Test
    void denseOnlySkipsLexicalSearchAndReturnsTopK() {
        DocumentChunkMapper mapper = mock(DocumentChunkMapper.class);
        EmbeddingProvider embedding = embedding();
        RerankerProvider reranker = mock(RerankerProvider.class);
        when(mapper.denseSearch(eq(3L), eq(7L), eq("MEMBER"), eq("{11}"), eq("[0.1,0.2]"), eq(4)))
                .thenReturn(List.of(chunk(1, 21, 0.9, 0.0), chunk(2, 22, 0.8, 0.0), chunk(3, 23, 0.7, 0.0)));

        RagRetrievalService service = service(mapper, embedding, reranker, false, "none");
        RetrievalExecution execution = service.retrieveDetailed(user, List.of(11L), "差旅住宿标准", RetrievalMode.DENSE_ONLY);

        assertEquals(2, execution.results().size());
        assertEquals("DENSE_ONLY", execution.trace().mode());
        assertEquals(3, execution.trace().vectorCandidates().size());
        assertTrue(execution.trace().lexicalCandidates().isEmpty());
        verify(mapper, never()).lexicalSearch(any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(reranker);
    }

    @Test
    void hybridUsesBothCandidateListsAndFusesThem() {
        DocumentChunkMapper mapper = mock(DocumentChunkMapper.class);
        EmbeddingProvider embedding = embedding();
        RerankerProvider reranker = mock(RerankerProvider.class);
        when(mapper.denseSearch(any(), any(), any(), any(), any(), eq(4)))
                .thenReturn(List.of(chunk(1, 21, 0.9, 0.0), chunk(2, 22, 0.8, 0.0)));
        when(mapper.lexicalSearch(any(), any(), any(), any(), eq("差旅住宿标准"), any(), eq(4)))
                .thenReturn(List.of(chunk(3, 23, 0.0, 0.9), chunk(1, 21, 0.9, 0.8)));

        RagRetrievalService service = service(mapper, embedding, reranker, false, "none");
        RetrievalExecution execution = service.retrieveDetailed(user, List.of(11L), "差旅住宿标准", RetrievalMode.HYBRID);

        assertEquals(2, execution.results().size());
        assertEquals(1L, execution.results().getFirst().chunkId());
        assertEquals(2, execution.trace().vectorCandidates().size());
        assertEquals(2, execution.trace().lexicalCandidates().size());
        assertFalse(execution.trace().rerankerApplied());
        verify(reranker, never()).rerank(anyString(), anyList(), anyInt());
    }

    @Test
    void hybridRerankerRecordsWhetherRemoteRerankerWasActuallyApplied() {
        DocumentChunkMapper mapper = mock(DocumentChunkMapper.class);
        EmbeddingProvider embedding = embedding();
        RerankerProvider reranker = mock(RerankerProvider.class);
        ChunkSearchResult first = chunk(1, 21, 0.9, 0.2);
        ChunkSearchResult second = chunk(2, 22, 0.8, 0.3);
        when(mapper.denseSearch(any(), any(), any(), any(), any(), eq(4))).thenReturn(List.of(first, second));
        when(mapper.lexicalSearch(any(), any(), any(), any(), anyString(), any(), eq(4))).thenReturn(List.of(second, first));
        when(reranker.rerank(eq("差旅住宿标准"), anyList(), eq(2)))
                .thenReturn(List.of(second.withRerankScore(0.97), first.withRerankScore(0.12)));

        RagRetrievalService service = service(mapper, embedding, reranker, true, "cohere-compatible");
        RetrievalExecution execution = service.retrieveDetailed(user, List.of(11L), "差旅住宿标准", RetrievalMode.HYBRID_RERANKER);

        assertTrue(execution.trace().rerankerApplied());
        assertEquals("cohere-compatible", execution.trace().rerankerProvider());
        assertEquals(2L, execution.results().getFirst().chunkId());
        assertEquals(0.97, execution.results().getFirst().rerankScore(), 1e-9);
        assertEquals(2, execution.trace().rerankedCandidates().size());
    }

    private static EmbeddingProvider embedding() {
        EmbeddingProvider provider = mock(EmbeddingProvider.class);
        when(provider.embed(anyList())).thenReturn(List.of(new float[]{0.1f, 0.2f}));
        return provider;
    }

    private static RagRetrievalService service(DocumentChunkMapper mapper, EmbeddingProvider embedding,
                                               RerankerProvider reranker, boolean enabled, String provider) {
        return new RagRetrievalService(mapper, embedding, reranker,
                new AppProperties.Retrieval(4, 2, enabled, provider, "https://reranker.test/v1", "key", "model"),
                new ChineseQueryAnalyzer("差旅报销,住宿标准"));
    }

    private static ChunkSearchResult chunk(long id, long documentId, double vector, double lexical) {
        return new ChunkSearchResult(id, documentId, "doc-" + documentId, 1, "住宿标准", "住宿费用按标准报销。",
                vector, lexical, 0.0, null);
    }
}
