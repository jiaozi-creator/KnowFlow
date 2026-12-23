package com.knowflow.llmops;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface LlmCallMapper {
    @Insert("""
        insert into llm_call_event(tenant_id,user_id,operation,provider,model,status,prompt_tokens,completion_tokens,total_tokens,token_source,duration_ms,estimated_cost_usd,error_type)
        values(#{tenantId},#{userId},#{operation},#{provider},#{model},#{status},#{promptTokens},#{completionTokens},#{totalTokens},#{tokenSource},#{durationMs},#{estimatedCostUsd},#{errorType})
        """)
    int insert(LlmCallEvent event);

    @Select("""
        select count(*) as total_calls,
               count(*) filter(where status='SUCCESS') as successful_calls,
               count(*) filter(where status='FAILED') as failed_calls,
               coalesce(sum(total_tokens),0) as total_tokens,
               coalesce(sum(estimated_cost_usd),0) as estimated_cost_usd,
               coalesce(avg(duration_ms),0) as average_latency_ms,
               coalesce(percentile_cont(0.95) within group (order by duration_ms),0) as p95_latency_ms
          from llm_call_event
         where tenant_id=#{tenantId}
           and created_at >= now() - (#{days} || ' days')::interval
        """)
    LlmOpsDtos.Summary summary(@Param("tenantId") Long tenantId, @Param("days") int days);

    @Select("""
        select to_char(date_trunc('day',created_at),'YYYY-MM-DD') as day,
               count(*) as calls, coalesce(sum(total_tokens),0) as tokens,
               coalesce(sum(estimated_cost_usd),0) as estimated_cost_usd
          from llm_call_event
         where tenant_id=#{tenantId}
           and created_at >= now() - (#{days} || ' days')::interval
         group by date_trunc('day',created_at) order by date_trunc('day',created_at)
        """)
    List<LlmOpsDtos.DailyUsage> daily(@Param("tenantId") Long tenantId, @Param("days") int days);

    @Select("""
        select id, operation, provider, model, status, prompt_tokens, completion_tokens, total_tokens,
               token_source, duration_ms, estimated_cost_usd, error_type, created_at
          from llm_call_event
         where tenant_id=#{tenantId}
         order by created_at desc limit #{limit}
        """)
    List<LlmOpsDtos.RecentCall> recent(@Param("tenantId") Long tenantId, @Param("limit") int limit);
}
