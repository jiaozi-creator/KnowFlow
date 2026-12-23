package com.knowflow.evaluation;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class EvaluationDtos {
    private EvaluationDtos() {}

    public record CreateDatasetRequest(@NotNull Long knowledgeBaseId, @NotBlank String name, String description) {}
    public record CreateCaseRequest(@NotBlank @Size(max = 4000) String question,
                                    @Size(max = 12000) String expectedAnswer,
                                    @Size(max = 20) List<@NotNull @Positive Long> expectedDocumentIds,
                                    @Size(max = 50) List<@NotBlank @Size(max = 100) String> expectedKeywords) {}
    public record BulkCreateCasesRequest(@NotEmpty @Size(max = 500) List<@NotNull @Valid CreateCaseRequest> cases) {}
    public record RunRequest(String mode) {}
    public record ReviewRequest(@NotNull @Min(1) @Max(5) Integer score, String comment) {}

    public record DatasetView(Long id, Long knowledgeBaseId, String name, String description,
                               OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        static DatasetView from(EvalDatasetEntity e) {
            return new DatasetView(e.getId(), e.getKnowledgeBaseId(), e.getName(), e.getDescription(), e.getCreatedAt(), e.getUpdatedAt());
        }
    }
    public record CaseView(Long id, String question, String expectedAnswer, List<Long> expectedDocumentIds,
                           List<String> expectedKeywords, OffsetDateTime createdAt) {
        static CaseView from(EvalCaseEntity e) {
            return new CaseView(e.getId(), e.getQuestion(), e.getExpectedAnswer(), parseIds(e.getExpectedDocumentIds()),
                    parseLines(e.getExpectedKeywords()), e.getCreatedAt());
        }
    }
    public record RunView(Long id, Long datasetId, String status, Integer caseCount, Integer successCount,
                          Integer processedCount, Integer attemptNo, Long parentRunId,
                          Double recallAtK, Double mrr, Double precisionAtK, Double ndcgAtK,
                          Double keywordCoverage, Double averageLatencyMs,
                          Double averageRetrievalLatencyMs, Double averageFaithfulness, Double averageAnswerRelevancy, String retrievalMode,
                          String errorMessage, String configSnapshot, OffsetDateTime startedAt, OffsetDateTime finishedAt) {
        static RunView from(EvalRunEntity e) {
            return new RunView(e.getId(), e.getDatasetId(), e.getStatus(), e.getCaseCount(), e.getSuccessCount(),
                    e.getProcessedCount(), e.getAttemptNo(), e.getParentRunId(), e.getRecallAtK(), e.getMrr(),
                    e.getAveragePrecisionAtK(), e.getAverageNdcgAtK(), e.getKeywordCoverage(), e.getAverageLatencyMs(),
                    e.getAverageRetrievalLatencyMs(), e.getAverageFaithfulness(), e.getAverageAnswerRelevancy(), e.getRetrievalMode(),
                    e.getErrorMessage(), e.getConfigSnapshot(), e.getStartedAt(), e.getFinishedAt());
        }
    }
    public record ResultView(Long id, Long caseId, List<Long> retrievedDocumentIds, Double recallAtK,
                             Double reciprocalRank, Double precisionAtK, Double ndcgAtK, Double keywordCoverage, Long latencyMs, String answer,
                             String errorMessage, String retrievalMode, String retrievalTrace,
                             Long retrievalLatencyMs, Long embeddingMs, Long vectorSearchMs, Long fusionMs, Long lexicalSearchMs, Long rerankMs,
                             Double faithfulness, Double answerRelevancy, String judgeReason,
                             Integer humanScore, String humanComment) {
        static ResultView from(EvalResultEntity e) {
            List<Long> ids = parseIds(e.getRetrievedDocumentIds());
            return new ResultView(e.getId(), e.getCaseId(), ids, e.getRecallAtK(), e.getReciprocalRank(),
                    e.getPrecisionAtK(), e.getNdcgAtK(), e.getKeywordCoverage(), e.getLatencyMs(), e.getAnswer(), e.getErrorMessage(),
                    e.getRetrievalMode(), e.getRetrievalTrace(), e.getRetrievalLatencyMs(), e.getEmbeddingMs(), e.getVectorSearchMs(),
                    e.getFusionMs(), e.getLexicalSearchMs(), e.getRerankMs(), e.getFaithfulness(), e.getAnswerRelevancy(), e.getJudgeReason(),
                    e.getHumanScore(), e.getHumanComment());
        }
    }
    public record RunDetail(RunView run, List<ResultView> results) {}

    private static List<Long> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return java.util.Arrays.stream(raw.split(",")).map(String::trim).filter(v -> !v.isBlank()).map(Long::valueOf).toList();
    }
    private static List<String> parseLines(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return java.util.Arrays.stream(raw.split("\\n")).map(String::trim).filter(v -> !v.isBlank()).toList();
    }
}
