package com.knowflow.evaluation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("rag_eval_result")
public class EvalResultEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long runId;
    private Long caseId;
    private String retrievedDocumentIds;
    private Double recallAtK;
    private Double reciprocalRank;
    private Double precisionAtK;
    private Double ndcgAtK;
    private Double keywordCoverage;
    private Long latencyMs;
    private String answer;
    private String errorMessage;
    private String retrievalMode;
    private String retrievalTrace;
    private Long retrievalLatencyMs;
    private Long embeddingMs;
    private Long vectorSearchMs;
    private Long fusionMs;
    private Long lexicalSearchMs;
    private Long rerankMs;
    private Double faithfulness;
    private Double answerRelevancy;
    private String judgeReason;
    private Integer humanScore;
    private String humanComment;
}
