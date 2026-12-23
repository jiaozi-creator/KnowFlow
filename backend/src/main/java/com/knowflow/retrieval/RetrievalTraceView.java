package com.knowflow.retrieval;

import java.time.OffsetDateTime;

public record RetrievalTraceView(Long id, String retrievalMode, String queryText, String traceJson,
                                 OffsetDateTime createdAt) {}
