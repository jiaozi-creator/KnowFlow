package com.knowflow.llmops;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public final class LlmOpsDtos {
    private LlmOpsDtos() {}
    public record Summary(long totalCalls, long successfulCalls, long failedCalls, long totalTokens,
                          BigDecimal estimatedCostUsd, double averageLatencyMs, double p95LatencyMs) {}
    public record DailyUsage(String day, long calls, long tokens, BigDecimal estimatedCostUsd) {}
    public record RecentCall(Long id, String operation, String provider, String model, String status,
                             Long promptTokens, Long completionTokens, Long totalTokens, String tokenSource,
                             Long durationMs, BigDecimal estimatedCostUsd, String errorType, OffsetDateTime createdAt) {}
    public record Dashboard(Summary summary, List<DailyUsage> daily, List<RecentCall> recent) {}
}
