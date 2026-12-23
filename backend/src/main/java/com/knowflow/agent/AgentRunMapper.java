package com.knowflow.agent;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AgentRunMapper {
    @Insert("""
            insert into agent_run(tenant_id, user_id, message, knowledge_base_ids, provider, model, status)
            values(#{tenantId}, #{userId}, #{message}, cast(#{knowledgeBaseIds} as jsonb), #{provider}, #{model}, 'RUNNING')
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertRun(AgentRunEntity entity);

    @Update("""
            update agent_run
               set status=#{status}, answer=#{answer}, error_message=#{errorMessage},
                   tool_call_count=#{toolCallCount}, duration_ms=#{durationMs}, finished_at=now(),
                   checkpoint_json=cast(#{checkpointJson} as jsonb), approval_required=coalesce(#{approvalRequired},false)
             where id=#{id} and tenant_id=#{tenantId} and user_id=#{userId}
            """)
    int finishRun(AgentRunEntity entity);

    @Update("""
            update agent_run set status=case when #{status}='SUCCEEDED' and coalesce((checkpoint_json->>'limitReached')::boolean,false) then 'LIMIT_REACHED' else #{status} end,
                   approval_comment=#{comment}, reviewed_by=#{reviewerId}, reviewed_at=now()
             where id=#{id} and tenant_id=#{tenantId} and user_id=#{userId} and status='WAITING_APPROVAL'
            """)
    int updateApproval(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("userId") Long userId,
                       @Param("reviewerId") Long reviewerId, @Param("status") String status, @Param("comment") String comment);

    @Insert("""
            insert into agent_run_step(run_id, tenant_id, user_id, step_no, step_type, tool_name, model_name,
                status, input_summary, output_summary, input_chars, output_chars, duration_ms)
            values(#{runId}, #{tenantId}, #{userId}, #{stepNo}, #{stepType}, #{toolName}, #{modelName},
                #{status}, #{inputSummary}, #{outputSummary}, #{inputChars}, #{outputChars}, #{durationMs})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertStep(AgentRunStepEntity entity);

    @Select("""
            select id, tenant_id, user_id, message, knowledge_base_ids::text as knowledge_base_ids,
                   provider, model, status, answer, error_message, tool_call_count, duration_ms, created_at, finished_at,
                   approval_required, approval_comment, reviewed_by, reviewed_at, checkpoint_json::text as checkpoint_json
              from agent_run
             where tenant_id=#{tenantId} and user_id=#{userId}
             order by created_at desc limit #{limit}
            """)
    List<AgentRunEntity> listMine(@Param("tenantId") Long tenantId,
                                  @Param("userId") Long userId,
                                  @Param("limit") int limit);

    @Select("""
            select id, tenant_id, user_id, message, knowledge_base_ids::text as knowledge_base_ids,
                   provider, model, status, answer, error_message, tool_call_count, duration_ms, created_at, finished_at,
                   approval_required, approval_comment, reviewed_by, reviewed_at, checkpoint_json::text as checkpoint_json
              from agent_run
             where id=#{id} and tenant_id=#{tenantId} and user_id=#{userId}
            """)
    AgentRunEntity findMine(@Param("id") Long id, @Param("tenantId") Long tenantId,
                            @Param("userId") Long userId);

    @Select("""
            select * from agent_run_step
             where run_id=#{runId} and tenant_id=#{tenantId} and user_id=#{userId}
             order by step_no
            """)
    List<AgentRunStepEntity> listSteps(@Param("runId") Long runId,
                                       @Param("tenantId") Long tenantId,
                                       @Param("userId") Long userId);
}
