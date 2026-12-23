package com.knowflow.evaluation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

@Data
@TableName("rag_eval_case")
public class EvalCaseEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long datasetId;
    private String question;
    private String expectedAnswer;
    private String expectedDocumentIds;
    private String expectedKeywords;
    private OffsetDateTime createdAt;
}
