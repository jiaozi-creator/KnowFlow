package com.knowflow.evaluation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

@Data
@TableName("rag_eval_dataset")
public class EvalDatasetEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tenantId;
    private Long knowledgeBaseId;
    private Long createdBy;
    private String name;
    private String description;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
}
