package com.knowflow.ai;

import com.knowflow.retrieval.ChunkSearchResult;

import java.util.List;

/** Reorders retrieval candidates using a query-document relevance model. */
public interface RerankerProvider {
    List<ChunkSearchResult> rerank(String query, List<ChunkSearchResult> candidates, int topN);
}
