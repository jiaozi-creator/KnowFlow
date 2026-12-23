package com.knowflow.llmops;

import com.knowflow.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/llm-ops")
public class LlmOpsController {
    private final LlmOpsService service;
    public LlmOpsController(LlmOpsService service) { this.service = service; }
    @GetMapping("/dashboard")
    public ApiResponse<LlmOpsDtos.Dashboard> dashboard(
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(service.dashboard(days, limit));
    }
}
