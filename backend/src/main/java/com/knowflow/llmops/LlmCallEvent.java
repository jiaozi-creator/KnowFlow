package com.knowflow.llmops;

import lombok.Data;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
public class LlmCallEvent {
    private Long id;
    private Long tenantId;
    private Long userId;
    private String operation;
    private String provider;
    private String model;
    private String status;
    private Long promptTokens;
    private Long completionTokens;
    private Long totalTokens;
    private String tokenSource;
    private Long durationMs;
    private BigDecimal estimatedCostUsd;
    private String errorType;
    private OffsetDateTime createdAt;
}
