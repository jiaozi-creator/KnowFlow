package com.knowflow.retrieval;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.security.UserPrincipal;
import org.springframework.stereotype.Service;

@Service
public class RetrievalTraceService {
    private final RetrievalTraceMapper mapper;
    private final ObjectMapper objectMapper;

    public RetrievalTraceService(RetrievalTraceMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    public void save(UserPrincipal user, Long conversationId, Long messageId, RetrievalTrace trace) {
        try {
            mapper.insert(user.tenantId(), user.userId(), conversationId, messageId,
                    trace.mode(), trace.query(), objectMapper.writeValueAsString(trace));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize retrieval trace", ex);
        }
    }
}
