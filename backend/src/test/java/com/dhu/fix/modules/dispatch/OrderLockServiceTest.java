package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.service.OrderLockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderLockServiceTest {

    private ObjectProvider<RedissonClient> provider;
    private RedissonClient client;
    private RLock lock;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        provider = mock(ObjectProvider.class);
        client = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(provider.getIfAvailable()).thenReturn(client);
        when(client.getLock(anyString())).thenReturn(lock);
    }

    @Test
    void shouldExecuteActionAndReleaseLockWhenAcquired() throws InterruptedException {
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        OrderLockService service = new OrderLockService(provider, true);

        String result = service.executeWithLock(7L, () -> "assigned");

        assertEquals("assigned", result);
        verify(lock).unlock();
    }

    @Test
    void shouldRejectWhenOrderIsAlreadyLocked() throws InterruptedException {
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(false);
        OrderLockService service = new OrderLockService(provider, true);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.executeWithLock(7L, () -> "assigned"));

        assertEquals(409, error.getCode());
    }

    @Test
    void shouldFailClosedWhenRedisIsUnavailable() throws InterruptedException {
        when(lock.tryLock(anyLong(), any(TimeUnit.class)))
                .thenThrow(new RedisException("redis down"));
        OrderLockService service = new OrderLockService(provider, true);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.executeWithLock(7L, () -> "assigned"));

        assertEquals(503, error.getCode());
    }

    @Test
    void shouldSkipLockWhenDisabledForLocalDevelopment() {
        OrderLockService service = new OrderLockService(provider, false);

        assertEquals("done", service.executeWithLock(7L, () -> "done"));
        verifyNoInteractions(client);
    }
}
