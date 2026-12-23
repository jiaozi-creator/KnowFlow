package com.knowflow.retrieval;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RetrievalTraceMapper {
    @Insert("""
            insert into rag_retrieval_trace(tenant_id, user_id, conversation_id, message_id,
                retrieval_mode, query_text, trace_json)
            values(#{tenantId}, #{userId}, #{conversationId}, #{messageId},
                #{mode}, #{query}, cast(#{traceJson} as jsonb))
            """)
    void insert(@Param("tenantId") Long tenantId,
                @Param("userId") Long userId,
                @Param("conversationId") Long conversationId,
                @Param("messageId") Long messageId,
                @Param("mode") String mode,
                @Param("query") String query,
                @Param("traceJson") String traceJson);

    @org.apache.ibatis.annotations.Select("""
            select id, retrieval_mode, query_text, trace_json::text as trace_json, created_at
              from rag_retrieval_trace
             where tenant_id=#{tenantId} and user_id=#{userId}
             order by created_at desc limit #{limit}
            """)
    java.util.List<RetrievalTraceView> listRecent(@Param("tenantId") Long tenantId,
                                                  @Param("userId") Long userId,
                                                  @Param("limit") int limit);

}
