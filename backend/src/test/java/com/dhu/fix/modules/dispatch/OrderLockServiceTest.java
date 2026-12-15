package com.dhu.fix.modules.dispatch;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.dispatch.service.OrderLockService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DeadlockLoserDataAccessException;

import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 派单死锁重试逻辑的单元测试（不依赖数据库）。
 */
@ExtendWith(MockitoExtension.class)
class OrderLockServiceTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonClientProvider;

    private static DeadlockLoserDataAccessException deadlock() {
        return new DeadlockLoserDataAccessException("deadlock",
                new SQLException("Deadlock found", "40001", 1213));
    }

    @Test
    void shouldRetryOnDeadlockAndSucceed() {
        OrderLockService service = new OrderLockService(redissonClientProvider, false, 3, 1L);
        @SuppressWarnings("unchecked")
        Supplier<String> action = mock(Supplier.class);
        when(action.get())
                .thenThrow(deadlock())
                .thenReturn("ASSIGNED");

        assertEquals("ASSIGNED", service.executeWithLock(1L, action));
        verify(action, times(2)).get();
    }

    @Test
    void shouldRethrowAfterMaxAttempts() {
        OrderLockService service = new OrderLockService(redissonClientProvider, false, 2, 1L);
        @SuppressWarnings("unchecked")
        Supplier<String> action = mock(Supplier.class);
        DeadlockLoserDataAccessException fatal = deadlock();
        when(action.get()).thenThrow(fatal);

        assertSame(fatal, assertThrows(DeadlockLoserDataAccessException.class,
                () -> service.executeWithLock(1L, action)));
        verify(action, times(2)).get();
    }

    @Test
    void shouldNotRetryOtherExceptions() {
        OrderLockService service = new OrderLockService(redissonClientProvider, false, 3, 1L);
        @SuppressWarnings("unchecked")
        Supplier<String> action = mock(Supplier.class);
        when(action.get()).thenThrow(new BusinessException(409, "版本冲突"));

        assertThrows(BusinessException.class, () -> service.executeWithLock(1L, action));
        verify(action, times(1)).get();
    }

    @Test
    void shouldRetryUnderRedisLockWhenEnabled() throws Exception {
        OrderLockService service = new OrderLockService(redissonClientProvider, true, 3, 1L);
        RedissonClient client = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(redissonClientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        @SuppressWarnings("unchecked")
        Supplier<String> action = mock(Supplier.class);
        when(action.get())
                .thenThrow(deadlock())
                .thenReturn("ASSIGNED");

        assertEquals("ASSIGNED", service.executeWithLock(7L, action));
        verify(action, times(2)).get();
        verify(lock).unlock();
    }
}
