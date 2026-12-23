package com.knowflow.evaluation;

import com.knowflow.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/evaluations")
public class EvaluationController {
    private final EvaluationService service;

    public EvaluationController(EvaluationService service) { this.service = service; }

    @GetMapping("/datasets")
    public ApiResponse<List<EvaluationDtos.DatasetView>> listDatasets() {
        return ApiResponse.ok(service.listDatasets());
    }

    @PostMapping("/datasets")
    public ApiResponse<EvaluationDtos.DatasetView> createDataset(
            @Valid @RequestBody EvaluationDtos.CreateDatasetRequest request) {
        return ApiResponse.ok(service.createDataset(request));
    }

    @GetMapping("/datasets/{datasetId}/cases")
    public ApiResponse<List<EvaluationDtos.CaseView>> listCases(@PathVariable Long datasetId) {
        return ApiResponse.ok(service.listCases(datasetId));
    }

    @PostMapping("/datasets/{datasetId}/cases")
    public ApiResponse<EvaluationDtos.CaseView> createCase(@PathVariable Long datasetId,
            @Valid @RequestBody EvaluationDtos.CreateCaseRequest request) {
        return ApiResponse.ok(service.createCase(datasetId, request));
    }

    @PostMapping("/datasets/{datasetId}/cases/bulk")
    public ApiResponse<List<EvaluationDtos.CaseView>> createCases(@PathVariable Long datasetId,
            @Valid @RequestBody EvaluationDtos.BulkCreateCasesRequest request) {
        return ApiResponse.ok(service.createCases(datasetId, request));
    }

    @GetMapping("/datasets/{datasetId}/runs")
    public ApiResponse<List<EvaluationDtos.RunView>> listRuns(@PathVariable Long datasetId) {
        return ApiResponse.ok(service.listRuns(datasetId));
    }

    @PostMapping("/datasets/{datasetId}/runs")
    public ApiResponse<EvaluationDtos.RunView> run(@PathVariable Long datasetId,
            @RequestBody(required = false) EvaluationDtos.RunRequest request) {
        return ApiResponse.ok(service.run(datasetId, request == null ? null : request.mode()));
    }

    @PostMapping("/runs/{runId}/cancel")
    public ApiResponse<EvaluationDtos.RunView> cancel(@PathVariable Long runId) {
        return ApiResponse.ok(service.cancel(runId));
    }

    @PostMapping("/runs/{runId}/retry")
    public ApiResponse<EvaluationDtos.RunView> retry(@PathVariable Long runId) {
        return ApiResponse.ok(service.retry(runId));
    }

    @PatchMapping("/runs/{runId}/results/{resultId}/review")
    public ApiResponse<EvaluationDtos.RunView> review(@PathVariable Long runId,
            @PathVariable Long resultId, @Valid @RequestBody EvaluationDtos.ReviewRequest request) {
        return ApiResponse.ok(service.review(runId, resultId, request));
    }

    @GetMapping("/runs/{runId}")
    public ApiResponse<EvaluationDtos.RunDetail> getRun(@PathVariable Long runId) {
        return ApiResponse.ok(service.getRun(runId));
    }
}
