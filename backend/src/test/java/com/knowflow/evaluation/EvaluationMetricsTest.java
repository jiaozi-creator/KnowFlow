package com.knowflow.evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvaluationMetricsTest {
    @Test
    void recallAtKUsesExpectedDocumentSetAsDenominator() {
        assertEquals(2.0 / 3.0,
                EvaluationMetrics.recallAtK(List.of(10L, 20L, 30L), List.of(20L, 99L, 10L)), 1e-9);
    }

    @Test
    void reciprocalRankUsesFirstRelevantPosition() {
        assertEquals(0.5,
                EvaluationMetrics.reciprocalRank(List.of(20L, 30L), List.of(99L, 30L, 20L)), 1e-9);
    }

    @Test
    void precisionAtKUsesKAsDenominatorEvenWhenFewerResultsAreReturned() {
        assertEquals(2.0 / 5.0,
                EvaluationMetrics.precisionAtK(List.of(10L, 20L), List.of(20L, 99L, 10L), 5), 1e-9);
    }

    @Test
    void ndcgRewardsRelevantDocumentsAtHigherRanks() {
        double best = EvaluationMetrics.ndcgAtK(List.of(10L, 20L), List.of(10L, 20L, 99L), 3);
        double worse = EvaluationMetrics.ndcgAtK(List.of(10L, 20L), List.of(99L, 10L, 20L), 3);
        assertEquals(1.0, best, 1e-9);
        assertTrue(worse < best);
    }

    @Test
    void keywordCoverageIsCaseInsensitiveAndDistinct() {
        assertEquals(2.0 / 3.0,
                EvaluationMetrics.keywordCoverage("Policy permits hotel and taxi claims", List.of("hotel", "TAXI", "meal")), 1e-9);
    }

    @Test
    void missingExpectedLabelsAreNotSilentlyScoredAsZero() {
        assertTrue(Double.isNaN(EvaluationMetrics.recallAtK(List.of(), List.of(1L))));
        assertTrue(Double.isNaN(EvaluationMetrics.precisionAtK(List.of(), List.of(1L), 5)));
        assertTrue(Double.isNaN(EvaluationMetrics.ndcgAtK(List.of(), List.of(1L), 5)));
        assertTrue(Double.isNaN(EvaluationMetrics.keywordCoverage("answer", List.of())));
    }
}
