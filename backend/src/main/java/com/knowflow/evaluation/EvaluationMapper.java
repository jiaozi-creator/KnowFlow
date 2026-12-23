package com.knowflow.evaluation;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface EvaluationMapper {
    @Insert("""
            insert into rag_eval_dataset(tenant_id, knowledge_base_id, created_by, name, description)
            values(#{tenantId}, #{knowledgeBaseId}, #{createdBy}, #{name}, #{description})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertDataset(EvalDatasetEntity entity);

    @Select("select * from rag_eval_dataset where tenant_id=#{tenantId} and created_by=#{userId} order by updated_at desc")
    List<EvalDatasetEntity> listDatasets(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("select * from rag_eval_dataset where id=#{id} and tenant_id=#{tenantId} and created_by=#{userId}")
    EvalDatasetEntity findDataset(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Insert("""
            insert into rag_eval_case(tenant_id, dataset_id, question, expected_answer, expected_document_ids, expected_keywords)
            values(#{tenantId}, #{datasetId}, #{question}, #{expectedAnswer}, #{expectedDocumentIds}, #{expectedKeywords})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertCase(EvalCaseEntity entity);

    @Select("select * from rag_eval_case where tenant_id=#{tenantId} and dataset_id=#{datasetId} order by id")
    List<EvalCaseEntity> listCases(@Param("tenantId") Long tenantId, @Param("datasetId") Long datasetId);

    @Select("""
            select md5(jsonb_build_object(
                'knowledgeBase', (select jsonb_build_array(k.visibility) from knowledge_base k
                                  where k.id=#{knowledgeBaseId} and k.tenant_id=#{tenantId}),
                'documents', coalesce((select jsonb_agg(jsonb_build_array(d.id, d.current_version_id, dv.sha256, d.name) order by d.id)
                                         from document d
                                         join document_version dv on dv.id=d.current_version_id and dv.document_id=d.id
                                        where d.tenant_id=#{tenantId} and d.knowledge_base_id=#{knowledgeBaseId}
                                          and d.status='READY' and d.current_version_id is not null), '[]'::jsonb),
                'departmentAcl', coalesce((select jsonb_agg(a.department_id order by a.department_id)
                                             from knowledge_base_department_acl a
                                            where a.tenant_id=#{tenantId} and a.knowledge_base_id=#{knowledgeBaseId}), '[]'::jsonb),
                'memberAcl', coalesce((select jsonb_agg(a.organization_member_id order by a.organization_member_id)
                                         from knowledge_base_member_acl a
                                        where a.tenant_id=#{tenantId} and a.knowledge_base_id=#{knowledgeBaseId}), '[]'::jsonb),
                'tenantMembership', coalesce((select jsonb_agg(jsonb_build_array(om.id, om.user_id, om.department_id, om.role) order by om.id)
                                                from organization_member om where om.organization_id=#{tenantId}), '[]'::jsonb)
            )::text)
            """)
    String corpusFingerprint(@Param("tenantId") Long tenantId,
                             @Param("knowledgeBaseId") Long knowledgeBaseId);

    @Select("""
            select count(*) from document where tenant_id=#{tenantId} and knowledge_base_id=#{knowledgeBaseId}
              and status = 'READY' and current_version_id is not null
              and id = any(cast(#{documentIds} as bigint[]))
            """)
    int countExpectedDocuments(@Param("tenantId") Long tenantId,
                                @Param("knowledgeBaseId") Long knowledgeBaseId,
                                @Param("documentIds") String documentIds);

    @Insert("""
            insert into rag_eval_run(tenant_id, dataset_id, created_by, status, case_count, config_snapshot, retrieval_mode, attempt_no, parent_run_id)
            values(#{tenantId}, #{datasetId}, #{createdBy}, 'RUNNING', #{caseCount}, cast(#{configSnapshot} as jsonb), #{retrievalMode}, coalesce(#{attemptNo}, 1), #{parentRunId})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertRun(EvalRunEntity entity);

    @Update("""
            update rag_eval_run set status='COMPLETED', success_count=#{successCount}, recall_at_k=#{recallAtK},
                mrr=#{mrr}, keyword_coverage=#{keywordCoverage}, average_latency_ms=#{averageLatencyMs},
                average_retrieval_latency_ms=#{averageRetrievalLatencyMs}, average_faithfulness=#{averageFaithfulness},
                average_answer_relevancy=#{averageAnswerRelevancy}, average_precision_at_k=#{averagePrecisionAtK},
                average_ndcg_at_k=#{averageNdcgAtK}, processed_count=#{processedCount}, finished_at=now()
            where id=#{id} and tenant_id=#{tenantId}
            """)
    void completeRun(EvalRunEntity entity);

    @Update("""
            update rag_eval_run set status='FAILED', error_message=#{errorMessage}, finished_at=now()
            where id=#{id} and tenant_id=#{tenantId}
            """)
    void failRun(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("errorMessage") String errorMessage);

    @Update("update rag_eval_run set processed_count=#{processed}, success_count=#{successes} where id=#{id} and tenant_id=#{tenantId} and status='RUNNING' and cancel_requested=false")
    int updateProgress(@Param("id") Long id, @Param("tenantId") Long tenantId,
                       @Param("processed") int processed, @Param("successes") int successes);

    @Update("update rag_eval_run set cancel_requested=true where id=#{id} and tenant_id=#{tenantId} and created_by=#{userId} and status='RUNNING'")
    int requestCancel(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("select cancel_requested from rag_eval_run where id=#{id} and tenant_id=#{tenantId}")
    boolean isCancelRequested(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Update("update rag_eval_run set status='CANCELLED', cancel_requested=true, processed_count=#{processed}, success_count=#{successes}, finished_at=now(), error_message='Cancelled by user' where id=#{id} and tenant_id=#{tenantId} and status='RUNNING'")
    int cancelRun(@Param("id") Long id, @Param("tenantId") Long tenantId,
                  @Param("processed") int processed, @Param("successes") int successes);

    @Update("update rag_eval_run set parent_run_id=#{parentId}, attempt_no=#{attemptNo} where id=#{id} and tenant_id=#{tenantId}")
    int updateRetryMetadata(@Param("id") Long id, @Param("tenantId") Long tenantId,
                            @Param("parentId") Long parentId, @Param("attemptNo") int attemptNo);

    @Select("select * from rag_eval_run where id=#{id} and tenant_id=#{tenantId} and created_by=#{userId}")
    EvalRunEntity findRun(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("select * from rag_eval_run where dataset_id=#{datasetId} and tenant_id=#{tenantId} and created_by=#{userId} order by started_at desc")
    List<EvalRunEntity> listRuns(@Param("datasetId") Long datasetId,
                                 @Param("tenantId") Long tenantId,
                                 @Param("userId") Long userId);

    @Insert("""
            insert into rag_eval_result(tenant_id, run_id, case_id, retrieved_document_ids, recall_at_k,
                reciprocal_rank, keyword_coverage, latency_ms, answer, error_message, retrieval_mode,
                retrieval_trace, retrieval_latency_ms, embedding_ms, vector_search_ms, fusion_ms, lexical_search_ms, rerank_ms, faithfulness,
                answer_relevancy, judge_reason, precision_at_k, ndcg_at_k)
            values(#{tenantId}, #{runId}, #{caseId}, #{retrievedDocumentIds}, #{recallAtK}, #{reciprocalRank},
                #{keywordCoverage}, #{latencyMs}, #{answer}, #{errorMessage}, #{retrievalMode},
                cast(#{retrievalTrace} as jsonb), #{retrievalLatencyMs}, #{embeddingMs}, #{vectorSearchMs}, #{fusionMs}, #{lexicalSearchMs}, #{rerankMs},
                #{faithfulness}, #{answerRelevancy}, #{judgeReason}, #{precisionAtK}, #{ndcgAtK})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertResult(EvalResultEntity entity);

    @Select("select * from rag_eval_result where tenant_id=#{tenantId} and run_id=#{runId} order by id")
    List<EvalResultEntity> listResults(@Param("tenantId") Long tenantId, @Param("runId") Long runId);

    @Update("""
            update rag_eval_result er set human_score=#{score}, human_comment=#{comment}
             where er.id=#{resultId} and er.run_id=#{runId} and er.tenant_id=#{tenantId}
               and exists (select 1 from rag_eval_run r where r.id=er.run_id
                           and r.tenant_id=er.tenant_id and r.created_by=#{userId})
            """)
    int updateHumanReview(@Param("resultId") Long resultId, @Param("runId") Long runId,
                          @Param("tenantId") Long tenantId, @Param("userId") Long userId,
                          @Param("score") Integer score, @Param("comment") String comment);

}
