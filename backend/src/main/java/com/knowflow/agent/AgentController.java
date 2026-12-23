package com.knowflow.agent;

import com.knowflow.common.ApiResponse;
import com.knowflow.security.SecurityUtils;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/agent")
public class AgentController {
    private final AgentService agentService;
    public AgentController(AgentService agentService) { this.agentService = agentService; }

    @PostMapping("/run")
    public ApiResponse<AgentDtos.RunResponse> run(@Valid @RequestBody AgentDtos.RunRequest request) {
        return ApiResponse.ok(agentService.run(SecurityUtils.current(), request));
    }

    @PostMapping("/runs/{runId}/approve")
    public ApiResponse<AgentDtos.RunDetail> approve(@PathVariable Long runId,
            @Valid @RequestBody(required = false) AgentDtos.ApprovalRequest request) {
        return ApiResponse.ok(agentService.approve(SecurityUtils.current(), runId, request == null ? null : request.comment()));
    }

    @PostMapping("/runs/{runId}/reject")
    public ApiResponse<AgentDtos.RunDetail> reject(@PathVariable Long runId,
            @Valid @RequestBody(required = false) AgentDtos.ApprovalRequest request) {
        return ApiResponse.ok(agentService.reject(SecurityUtils.current(), runId, request == null ? null : request.comment()));
    }

    @PostMapping("/runs/{runId}/retry")
    public ApiResponse<AgentDtos.RunResponse> retry(@PathVariable Long runId) {
        return ApiResponse.ok(agentService.retry(SecurityUtils.current(), runId));
    }

    @GetMapping("/runs")
    public ApiResponse<List<AgentDtos.RunSummary>> listRuns(@RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(agentService.listRuns(SecurityUtils.current(), limit));
    }

    @GetMapping("/runs/{runId}")
    public ApiResponse<AgentDtos.RunDetail> getRun(@PathVariable Long runId) {
        return ApiResponse.ok(agentService.getRun(SecurityUtils.current(), runId));
    }
}
