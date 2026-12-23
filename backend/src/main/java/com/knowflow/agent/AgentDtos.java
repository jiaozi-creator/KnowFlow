package com.knowflow.agent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class AgentDtos {
    private AgentDtos() {}

    public record RunRequest(
            @NotEmpty @Size(max = 10) List<@NotNull @Positive Long> knowledgeBaseIds,
            @NotBlank @Size(max = 4000) String message,
            Boolean requireApproval) {
        public RunRequest(List<Long> knowledgeBaseIds, String message) { this(knowledgeBaseIds, message, false); }
    }
    public record ApprovalRequest(@Size(max = 1000) String comment) {}

    public record ToolExecutionView(String toolName, String status, long durationMs, String resultExcerpt) {}

    public record RunResponse(Long runId, String status, String answer,
                              List<ToolExecutionView> toolExecutions, long durationMs) {}

    public record RunSummary(Long id, String message, String status, String answer,
                             String provider, String model, Integer toolCallCount, Long durationMs,
                             OffsetDateTime createdAt, OffsetDateTime finishedAt,
                             Boolean approvalRequired, String approvalComment, Long reviewedBy, OffsetDateTime reviewedAt) {
        public static RunSummary from(AgentRunEntity entity) {
            return new RunSummary(entity.getId(), entity.getMessage(), entity.getStatus(), entity.getAnswer(),
                    entity.getProvider(), entity.getModel(), entity.getToolCallCount(), entity.getDurationMs(),
                    entity.getCreatedAt(), entity.getFinishedAt(), entity.getApprovalRequired(),
                    entity.getApprovalComment(), entity.getReviewedBy(), entity.getReviewedAt());
        }
    }

    public record RunStepView(Long id, Integer stepNo, String stepType, String toolName, String modelName, String status,
                              String inputSummary, String outputSummary, Integer inputChars, Integer outputChars,
                              Long durationMs, OffsetDateTime createdAt) {
        public static RunStepView from(AgentRunStepEntity entity) {
            return new RunStepView(entity.getId(), entity.getStepNo(), entity.getStepType(), entity.getToolName(),
                    entity.getModelName(), entity.getStatus(), entity.getInputSummary(), entity.getOutputSummary(),
                    entity.getInputChars(), entity.getOutputChars(), entity.getDurationMs(), entity.getCreatedAt());
        }
    }

    public record RunDetail(RunSummary run, List<RunStepView> steps) {}
}
