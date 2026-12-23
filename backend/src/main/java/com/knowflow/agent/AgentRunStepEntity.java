package com.knowflow.agent;

import lombok.Data;

import java.time.OffsetDateTime;

@Data
public class AgentRunStepEntity {
    private Long id;
    private Long runId;
    private Long tenantId;
    private Long userId;
    private Integer stepNo;
    private String stepType;
    private String toolName;
    private String modelName;
    private String status;
    private String inputSummary;
    private String outputSummary;
    private Integer inputChars;
    private Integer outputChars;
    private Long durationMs;
    private OffsetDateTime createdAt;
}
