package com.knowflow.evaluation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

@Data
@TableName("rag_eval_run")
public class EvalRunEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetId;
    private Long createdBy;
    private String status;
    private Integer caseCount;
    private Integer successCount;
    private Integer processedCount;
    private Boolean cancelRequested;
    private Integer attemptNo;
    private Long parentRunId;
    private Double averagePrecisionAtK;
    private Double averageNdcgAtK;
    private Double recallAtK;
    private Double mrr;
    private Double keywordCoverage;
    private Double averageLatencyMs;
    private String retrievalMode;
    private Double averageRetrievalLatencyMs;
    private Double averageFaithfulness;
    private Double averageAnswerRelevancy;
    private String errorMessage;
    private String configSnapshot;
    private OffsetDateTime startedAt;
    private OffsetDateTime finishedAt;
}
