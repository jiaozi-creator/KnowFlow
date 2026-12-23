package com.knowflow.llmops;

import com.knowflow.security.SecurityUtils;
import com.knowflow.common.BusinessException;
import org.springframework.stereotype.Service;

@Service
public class LlmOpsService {
    private final LlmCallMapper mapper;
    public LlmOpsService(LlmCallMapper mapper) { this.mapper = mapper; }
    public LlmOpsDtos.Dashboard dashboard(int requestedDays, int requestedLimit) {
        if (!SecurityUtils.isTenantAdmin()) throw BusinessException.forbidden("仅企业管理员可查看租户级 LLMOps 数据");
        Long tenantId = SecurityUtils.current().tenantId();
        int days = Math.max(1, Math.min(requestedDays, 90));
        int limit = Math.max(1, Math.min(requestedLimit, 100));
        return new LlmOpsDtos.Dashboard(mapper.summary(tenantId, days), mapper.daily(tenantId, days), mapper.recent(tenantId, limit));
    }
}
