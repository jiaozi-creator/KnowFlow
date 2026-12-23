package com.knowflow.agent;

import lombok.Data;

import java.time.OffsetDateTime;

@Data
public class AgentRunEntity {
    private Long id;
    private Long tenantId;
    private Long userId;
    private String message;
    private String knowledgeBaseIds;
    private String provider;
    private String model;
    private String status;
    private String answer;
    private String errorMessage;
    private Integer toolCallCount;
    private Long durationMs;
    private OffsetDateTime createdAt;
    private OffsetDateTime finishedAt;
    private Boolean approvalRequired;
    private String approvalComment;
    private Long reviewedBy;
    private OffsetDateTime reviewedAt;
    private String checkpointJson;
}
