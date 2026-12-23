package com.knowflow.evaluation;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Deterministic, transparent retrieval and answer metrics. */
public final class EvaluationMetrics {
    private EvaluationMetrics() {}

    public static double recallAtK(List<Long> expected, List<Long> retrieved) {
        if (expected == null || expected.isEmpty()) return Double.NaN;
        Set<Long> relevant = new HashSet<>(expected);
        long hits = retrieved.stream().filter(relevant::contains).distinct().count();
        return (double) hits / relevant.size();
    }

    public static double precisionAtK(List<Long> expected, List<Long> retrieved, int k) {
        if (expected == null || expected.isEmpty() || k < 1) return Double.NaN;
        Set<Long> relevant = new HashSet<>(expected);
        List<Long> top = retrieved == null ? List.of() : retrieved.stream().limit(k).toList();
        if (top.isEmpty()) return 0.0;
        long hits = top.stream().filter(relevant::contains).distinct().count();
        return (double) hits / k;
    }

    public static double ndcgAtK(List<Long> expected, List<Long> retrieved, int k) {
        if (expected == null || expected.isEmpty() || k < 1) return Double.NaN;
        Set<Long> relevant = new HashSet<>(expected);
        List<Long> top = retrieved == null ? List.of() : retrieved.stream().limit(k).toList();
        double dcg = 0.0;
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < top.size(); i++) {
            Long id = top.get(i);
            if (id != null && relevant.contains(id) && seen.add(id)) dcg += 1.0 / log2(i + 2.0);
        }
        int idealHits = Math.min(k, relevant.size());
        double ideal = 0.0;
        for (int i = 0; i < idealHits; i++) ideal += 1.0 / log2(i + 2.0);
        return ideal == 0.0 ? 0.0 : dcg / ideal;
    }

    public static double reciprocalRank(List<Long> expected, List<Long> retrieved) {
        if (expected == null || expected.isEmpty()) return Double.NaN;
        Set<Long> relevant = new HashSet<>(expected);
        for (int i = 0; i < retrieved.size(); i++) if (relevant.contains(retrieved.get(i))) return 1.0 / (i + 1);
        return 0.0;
    }

    /** Exact case-insensitive keyword coverage; not a semantic faithfulness score. */
    public static double keywordCoverage(String answer, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) return Double.NaN;
        String normalized = answer == null ? "" : answer.toLowerCase(Locale.ROOT);
        long hits = keywords.stream().filter(k -> k != null && !k.isBlank())
                .distinct().filter(k -> normalized.contains(k.toLowerCase(Locale.ROOT))).count();
        long total = keywords.stream().filter(k -> k != null && !k.isBlank()).distinct().count();
        return total == 0 ? Double.NaN : (double) hits / total;
    }

    private static double log2(double value) { return Math.log(value) / Math.log(2.0); }
}
