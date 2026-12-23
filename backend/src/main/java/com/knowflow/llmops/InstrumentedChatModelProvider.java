package com.knowflow.llmops;

import com.knowflow.ai.ChatModelProvider;
import java.util.List;

public final class InstrumentedChatModelProvider implements ChatModelProvider {
    private final ChatModelProvider delegate;
    private final LlmCallRecorder recorder;
    private final String provider;
    private final String model;

    public InstrumentedChatModelProvider(ChatModelProvider delegate, LlmCallRecorder recorder, String provider, String model) {
        this.delegate = delegate; this.recorder = recorder; this.provider = provider; this.model = model;
    }
    @Override public String answer(String systemPrompt, String userPrompt) {
        long start = System.nanoTime();
        try {
            Completion completion = delegate.complete(List.of(ChatMessage.system(systemPrompt), ChatMessage.user(userPrompt)), List.of());
            String answer = completion == null || completion.content() == null ? "" : completion.content();
            Usage usage = completion == null ? null : completion.usage();
            recorder.record("CHAT", provider, model, "SUCCESS",
                    usage == null ? LlmCallRecorder.estimateTokens(systemPrompt + "\n" + userPrompt) : usage.promptTokens(),
                    usage == null ? LlmCallRecorder.estimateTokens(answer) : usage.completionTokens(),
                    usage == null ? "ESTIMATED" : "PROVIDER", elapsed(start), null);
            return answer;
        } catch (RuntimeException ex) {
            recorder.record("CHAT", provider, model, "FAILED",
                    LlmCallRecorder.estimateTokens(systemPrompt + "\n" + userPrompt), 0,
                    "ESTIMATED", elapsed(start), ex.getClass().getSimpleName());
            throw ex;
        }
    }
    @Override public Completion complete(List<ChatMessage> messages, List<ToolDefinition> tools) {
        long start = System.nanoTime();
        String input = messages == null ? "" : messages.stream().map(m -> String.valueOf(m.content())).reduce("", (a,b) -> a + b);
        try {
            Completion result = delegate.complete(messages, tools);
            Usage usage = result.usage();
            recorder.record("CHAT", provider, model, "SUCCESS",
                    usage == null ? LlmCallRecorder.estimateTokens(input) : usage.promptTokens(),
                    usage == null ? LlmCallRecorder.estimateTokens(result.content()) : usage.completionTokens(),
                    usage == null ? "ESTIMATED" : "PROVIDER", elapsed(start), null);
            return result;
        } catch (RuntimeException ex) {
            recorder.record("CHAT", provider, model, "FAILED", LlmCallRecorder.estimateTokens(input), 0,
                    "ESTIMATED", elapsed(start), ex.getClass().getSimpleName());
            throw ex;
        }
    }
    private static long elapsed(long start) { return (System.nanoTime() - start) / 1_000_000; }
}
