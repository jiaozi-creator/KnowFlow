package com.knowflow.agent;



/** Counts claims, including crashed attempts. Retry only transient failures. */
public final class RuntimePolicy {
    private RuntimePolicy() {}
    public static final int MAX_FAILURES = 3;

    public enum Outcome { SUCCESS, RETRY, INVALID_TOOL, UNAVAILABLE, INTERRUPTED, EXHAUSTED }
    public record Schedule(int failures, int delaySeconds, boolean stop) {}
    public static Schedule after(Outcome outcome,int previous,int attempts) {
        if (outcome == Outcome.SUCCESS) return new Schedule(0,0,false);
        int n=previous+1;
        boolean stop=outcome==Outcome.UNAVAILABLE || n>=MAX_FAILURES || attempts>=ReviewEngine.MAX_CALLS;
        return new Schedule(n,stop?0:Math.min(60, 2 << Math.min(4,previous)),stop);
    }
}
