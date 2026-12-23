package com.knowflow.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChineseQueryAnalyzerTest {
    private final ChineseQueryAnalyzer analyzer = new ChineseQueryAnalyzer("差旅报销,向量检索");

    @Test
    void keepsDomainTermsAndCreatesChineseNgrams() {
        List<String> tokens = analyzer.analyze("员工差旅报销的住宿标准是多少？");
        assertTrue(tokens.contains("差旅报销"));
        assertTrue(tokens.contains("住宿标准"));
        assertTrue(tokens.contains("员工"));
        assertTrue(tokens.contains("报销"));
    }

    @Test
    void keepsEnglishIdentifiersAndNumbers() {
        List<String> tokens = analyzer.analyze("RAG 2.1 的 Recall@5 指标");
        assertTrue(tokens.contains("rag"));
        assertTrue(tokens.contains("2.1"));
        assertTrue(tokens.contains("recall"));
        assertTrue(tokens.contains("5"));
    }
    @Test
    void normalizesFullWidthIdentifiersAndConfiguredDomainTerms() {
        ChineseQueryAnalyzer custom = new ChineseQueryAnalyzer("报销制度,ＢＧＥ重排器");
        List<String> tokens = custom.analyze("ＲＡＧ系统使用BGE重排器优化报销制度");
        assertTrue(tokens.contains("rag"));
        assertTrue(tokens.contains("bge"));
        assertTrue(tokens.contains("bge重排器"));
        assertTrue(tokens.contains("报销制度"));
    }

    @Test
    void keepsTechnicalIdentifiersAndMetricNotationAsWholeTokens() {
        List<String> tokens = analyzer.analyze("RAG 的 Recall@5 与 C++ 组件如何协作？");
        assertTrue(tokens.contains("rag"));
        assertTrue(tokens.contains("recall@5"));
        assertTrue(tokens.contains("c++"));
    }

    @Test
    void boundsTokenCountForLongChineseQueries() {
        List<String> tokens = analyzer.analyze("差旅报销".repeat(200));
        assertTrue(tokens.size() <= 48);
        assertTrue(tokens.contains("差旅报销"));
    }

}
