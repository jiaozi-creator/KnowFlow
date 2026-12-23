package com.knowflow.retrieval;

import java.util.List;

public record RetrievalExecution(List<ChunkSearchResult> results, RetrievalTrace trace) {}
