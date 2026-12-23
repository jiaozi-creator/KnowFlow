package com.knowflow.agent;

import com.knowflow.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static com.knowflow.agent.ReviewService.*;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {
    private final ReviewService service;
    public ReviewController(ReviewService service) { this.service=service; }
    public record Create(UUID requestId, long kb, String goal, String mode) {}
    public record Action(int rev, String decision) {}
    public record Resolution(String text) {}

    @PostMapping
    public ApiResponse<Run> create(@RequestBody Create b) {
        return ApiResponse.ok(service.create(b.requestId(),b.kb(),b.goal(),b.mode()));
    }
    @GetMapping
    public ApiResponse<List<History>> history(@RequestParam long kb) {
        return ApiResponse.ok(service.history(kb));
    }
    @GetMapping("/usage")
    public ApiResponse<Usage> usage(@RequestParam long kb) {
        return ApiResponse.ok(service.usage(kb));
    }
    @GetMapping("/{id}")
    public ApiResponse<Run> read(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }
    @GetMapping("/{id}/precedents")
    public ApiResponse<List<Precedent>> precedents(@PathVariable UUID id) {
        return ApiResponse.ok(service.precedents(id));
    }
    @GetMapping("/{id}/trace")
    public ApiResponse<List<Span>> trace(@PathVariable UUID id) {
        return ApiResponse.ok(service.trace(id));
    }
    @PostMapping("/{id}/decision")
    public ApiResponse<Run> decision(@PathVariable UUID id,@RequestBody Action b) {
        return ApiResponse.ok(service.decide(id,b.rev(),b.decision()));
    }
    @PostMapping("/{id}/resolve")
    public ApiResponse<Run> resolve(@PathVariable UUID id,@RequestBody Resolution b) {
        return ApiResponse.ok(service.resolve(id,b.text()));
    }
}
