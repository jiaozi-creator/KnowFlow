package com.knowflow.evaluation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knowflow.ai.ChatModelProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EvaluationJudgeTest {
    @Test
    void parsesJsonScoreFromModelJudgeResponse() {
        ChatModelProvider provider = (system, user) -> "```json\n{\"score\":0.87,\"reason\":\"主要事实均有依据\"}\n```";
        EvaluationJudge judge = new EvaluationJudge(provider, new ObjectMapper());
        EvaluationJudge.JudgeResult result = judge.faithfulness("question", "answer", "context");
        assertEquals(0.87, result.score(), 1e-9);
        assertEquals("主要事实均有依据", result.reason());
    }
}
