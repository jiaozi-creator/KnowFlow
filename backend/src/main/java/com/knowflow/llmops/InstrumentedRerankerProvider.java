package com.knowflow.llmops;

import com.knowflow.ai.RerankerProvider;
import com.knowflow.retrieval.ChunkSearchResult;
import java.util.List;

public final class InstrumentedRerankerProvider implements RerankerProvider {
    private final RerankerProvider delegate; private final LlmCallRecorder recorder;
    private final String provider; private final String model;
    public InstrumentedRerankerProvider(RerankerProvider delegate, LlmCallRecorder recorder, String provider, String model) {
        this.delegate=delegate; this.recorder=recorder; this.provider=provider; this.model=model;
    }
    @Override public List<ChunkSearchResult> rerank(String query, List<ChunkSearchResult> candidates, int topN) {
        long start=System.nanoTime(); String input=query+"\n"+(candidates==null?"":candidates.stream().map(ChunkSearchResult::content).reduce("",(a,b)->a+b));
        try { List<ChunkSearchResult> result=delegate.rerank(query,candidates,topN); recorder.record("RERANK",provider,model,"SUCCESS",LlmCallRecorder.estimateTokens(input),0,"ESTIMATED",elapsed(start),null); return result; }
        catch(RuntimeException ex) { recorder.record("RERANK",provider,model,"FAILED",LlmCallRecorder.estimateTokens(input),0,"ESTIMATED",elapsed(start),ex.getClass().getSimpleName()); throw ex; }
    }
    private static long elapsed(long start) { return (System.nanoTime()-start)/1_000_000; }
}
