package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.service.OrderLockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrderLockServiceTest {

    private ObjectProvider<StringRedisTemplate> provider;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        provider = mock(ObjectProvider.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(provider.getIfAvailable()).thenReturn(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void shouldExecuteActionWhenLockAcquired() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        OrderLockService service = new OrderLockService(provider, true);

        String result = service.executeWithLock(7L, () -> "assigned");

        assertEquals("assigned", result);
    }

    @Test
    void shouldRejectWhenOrderIsAlreadyLocked() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
        OrderLockService service = new OrderLockService(provider, true);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.executeWithLock(7L, () -> "assigned"));

        assertEquals(409, error.getCode());
    }

    @Test
    void shouldFailClosedWhenRedisIsUnavailable() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new RedisSystemException("redis down", new RuntimeException()));
        OrderLockService service = new OrderLockService(provider, true);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.executeWithLock(7L, () -> "assigned"));

        assertEquals(503, error.getCode());
    }
}
