package com.knowflow.chat;

import com.knowflow.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatRateLimitServiceTest {
    @SuppressWarnings("unchecked")
    @Test
    void usesSeparateRedisCountersForAgentRunsAndRetrievalToolCalls() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment(anyString())).thenReturn(1L);
        ChatRateLimitService service = new ChatRateLimitService(redis);

        service.checkAgentRun(3L, 7L);
        service.checkToolCall(3L, 7L);

        verify(values).increment("knowflow:agent:run:rate:3:7");
        verify(values).increment("knowflow:tool:rate:3:7");
        verify(redis, times(2)).expire(anyString(), eq(Duration.ofMinutes(1)));
    }

    @SuppressWarnings("unchecked")
    @Test
    void rejectsAgentRunWhenPerMinuteBudgetIsExceeded() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment("knowflow:agent:run:rate:3:7")).thenReturn(11L);
        ChatRateLimitService service = new ChatRateLimitService(redis);

        assertThrows(BusinessException.class, () -> service.checkAgentRun(3L, 7L));
    }
}
