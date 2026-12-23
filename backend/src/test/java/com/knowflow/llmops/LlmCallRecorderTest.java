package com.knowflow.llmops;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LlmCallRecorderTest {
    @Test void tokenEstimatorHandlesNullAndMultilingualText() {
        assertEquals(0, LlmCallRecorder.estimateTokens(null));
        assertTrue(LlmCallRecorder.estimateTokens("企业知识库检索") > 0);
        assertTrue(LlmCallRecorder.estimateTokens("Hello world") > 0);
    }
}
