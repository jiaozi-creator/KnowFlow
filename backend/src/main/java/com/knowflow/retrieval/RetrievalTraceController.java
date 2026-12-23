package com.knowflow.retrieval;

import com.knowflow.common.ApiResponse;
import com.knowflow.security.SecurityUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/retrieval/traces")
public class RetrievalTraceController {
    private final RetrievalTraceMapper mapper;
    public RetrievalTraceController(RetrievalTraceMapper mapper) { this.mapper = mapper; }

    @GetMapping
    public ApiResponse<List<RetrievalTraceView>> list(@RequestParam(defaultValue = "50") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        var user = SecurityUtils.current();
        return ApiResponse.ok(mapper.listRecent(user.tenantId(), user.userId(), safeLimit));
    }
}
