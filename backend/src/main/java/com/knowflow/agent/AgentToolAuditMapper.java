package com.knowflow.agent;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AgentToolAuditMapper {
    @Insert("""
            insert into agent_tool_execution(tenant_id, user_id, tool_name, arguments_json, result_excerpt, status, duration_ms)
            values(#{tenantId}, #{userId}, #{toolName}, cast(#{argumentsJson} as jsonb), #{resultExcerpt}, #{status}, #{durationMs})
            """)
    void insert(@Param("tenantId") Long tenantId, @Param("userId") Long userId,
                @Param("toolName") String toolName, @Param("argumentsJson") String argumentsJson,
                @Param("resultExcerpt") String resultExcerpt, @Param("status") String status,
                @Param("durationMs") long durationMs);
}
