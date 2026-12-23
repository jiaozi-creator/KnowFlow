package com.knowflow.llmops;

import com.knowflow.ai.EmbeddingProvider;
import java.util.List;

public final class InstrumentedEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingProvider delegate; private final LlmCallRecorder recorder;
    private final String provider; private final String model;
    public InstrumentedEmbeddingProvider(EmbeddingProvider delegate, LlmCallRecorder recorder, String provider, String model) {
        this.delegate=delegate; this.recorder=recorder; this.provider=provider; this.model=model;
    }
    @Override public List<float[]> embed(List<String> texts) {
        long start=System.nanoTime(); String input=texts==null?"":String.join("\n",texts);
        try { List<float[]> result=delegate.embed(texts); recorder.record("EMBEDDING",provider,model,"SUCCESS",LlmCallRecorder.estimateTokens(input),0,"ESTIMATED",elapsed(start),null); return result; }
        catch(RuntimeException ex) { recorder.record("EMBEDDING",provider,model,"FAILED",LlmCallRecorder.estimateTokens(input),0,"ESTIMATED",elapsed(start),ex.getClass().getSimpleName()); throw ex; }
    }
    @Override public int dimensions() { return delegate.dimensions(); }
    private static long elapsed(long start) { return (System.nanoTime()-start)/1_000_000; }
}
