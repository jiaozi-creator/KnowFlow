package com.knowflow.llmops;

import com.knowflow.security.SecurityUtils;
import com.knowflow.security.UserPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class LlmCallRecorder {
    private static final Logger log = LoggerFactory.getLogger(LlmCallRecorder.class);
    private final LlmCallMapper mapper;
    private final BigDecimal inputPrice;
    private final BigDecimal outputPrice;
    private final BigDecimal embeddingPrice;
    private final BigDecimal rerankerPrice;
    private final ThreadLocal<Long> tenantScope = new ThreadLocal<>();
    private final ThreadLocal<Long> userScope = new ThreadLocal<>();

    public LlmCallRecorder(LlmCallMapper mapper,
            @Value("${knowflow.llm-ops.input-price-per-million:0}") BigDecimal inputPrice,
            @Value("${knowflow.llm-ops.output-price-per-million:0}") BigDecimal outputPrice,
            @Value("${knowflow.llm-ops.embedding-price-per-million:0}") BigDecimal embeddingPrice,
            @Value("${knowflow.llm-ops.reranker-price-per-million:0}") BigDecimal rerankerPrice) {
        this.mapper = mapper;
        this.inputPrice = inputPrice.max(BigDecimal.ZERO);
        this.outputPrice = outputPrice.max(BigDecimal.ZERO);
        this.embeddingPrice = embeddingPrice.max(BigDecimal.ZERO);
        this.rerankerPrice = rerankerPrice.max(BigDecimal.ZERO);
    }

    public void record(String operation, String provider, String model, String status,
                       long promptTokens, long completionTokens, String tokenSource,
                       long durationMs, String errorType) {
        try {
            UserPrincipal user = null;
            try { user = SecurityUtils.current(); } catch (RuntimeException ignored) { /* background worker */ }
            LlmCallEvent event = new LlmCallEvent();
            event.setTenantId(user == null ? tenantScope.get() : user.tenantId());
            event.setUserId(user == null ? userScope.get() : user.userId());
            event.setOperation(operation);
            event.setProvider(provider);
            event.setModel(model);
            event.setStatus(status);
            event.setPromptTokens(Math.max(0, promptTokens));
            event.setCompletionTokens(Math.max(0, completionTokens));
            event.setTotalTokens(Math.max(0, promptTokens) + Math.max(0, completionTokens));
            event.setTokenSource(tokenSource == null ? "UNKNOWN" : tokenSource);
            event.setDurationMs(Math.max(0, durationMs));
            BigDecimal operationInputPrice = "EMBEDDING".equals(operation) ? embeddingPrice
                    : "RERANK".equals(operation) ? rerankerPrice : inputPrice;
            BigDecimal operationOutputPrice = "CHAT".equals(operation) ? outputPrice : BigDecimal.ZERO;
            if (operationInputPrice.signum() > 0 || operationOutputPrice.signum() > 0) {
                BigDecimal cost = operationInputPrice.multiply(BigDecimal.valueOf(promptTokens))
                        .add(operationOutputPrice.multiply(BigDecimal.valueOf(completionTokens)))
                        .divide(BigDecimal.valueOf(1_000_000), 8, RoundingMode.HALF_UP);
                event.setEstimatedCostUsd(cost);
            }
            event.setErrorType(errorType);
            mapper.insert(event);
        } catch (Exception ex) {
            // Observability must not break the business request.
            log.warn("Unable to persist LLM call telemetry: {}", ex.getClass().getSimpleName());
        }
    }

    public void withTenant(Long tenantId, Runnable action) { withScope(tenantId, null, action); }

    public void withScope(Long tenantId, Long userId, Runnable action) {
        Long previousTenant = tenantScope.get();
        Long previousUser = userScope.get();
        tenantScope.set(tenantId);
        if (userId == null) userScope.remove(); else userScope.set(userId);
        try { action.run(); }
        finally {
            if (previousTenant == null) tenantScope.remove(); else tenantScope.set(previousTenant);
            if (previousUser == null) userScope.remove(); else userScope.set(previousUser);
        }
    }

    public static long estimateTokens(String text) {
        if (text == null || text.isBlank()) return 0;
        // Deliberately labelled ESTIMATED; multilingual tokenization varies by provider.
        return Math.max(1, (long) Math.ceil(text.codePointCount(0, text.length()) / 2.5));
    }
}
