package com.dhu.fix.modules.audit;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.CurrentActorProvider;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.modules.audit.annotation.OperationLog;
import com.dhu.fix.modules.audit.aspect.OperationLogAspect;
import com.dhu.fix.modules.audit.service.OperationLogWriter;
import com.dhu.fix.modules.audit.util.SensitiveDataMasker;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * EXP-M4-03 C7 真实 AOP 环绕隔离验证：OperationLogWriter 代理抛出建连失败与提交期异常时，
 * 切面外层 persistSafely 必须彻底隔离故障，不破坏正常业务返回，也不覆盖原业务异常。
 */
class OperationLogAspectIsolationTest {

    static class TargetService {
        @OperationLog(action = "ISOLATION_OK", targetType = "REPAIR_ORDER", targetIdSpel = "#id")
        public String succeed(long id) {
            return "ok-" + id;
        }

        @OperationLog(action = "ISOLATION_FAIL", targetType = "REPAIR_ORDER", targetIdSpel = "#id")
        public void failBusiness(long id) {
            throw new IllegalArgumentException("biz-error-" + id);
        }
    }

    @Test
    void shouldIsolateCannotCreateTransactionAndCommitFailuresWithoutAffectingCaller() {
        OperationLogWriter writerProxy = Mockito.mock(OperationLogWriter.class);
        doThrow(new CannotCreateTransactionException("pool exhausted"))
                .doThrow(new TransactionSystemException("commit failure"))
                .when(writerProxy).saveIndependently(any());

        ActorAccessor actorAccessor = new ActorAccessor(new org.springframework.beans.factory.support.StaticListableBeanFactory()
                .getBeanProvider(CurrentActorProvider.class));
        // Wrap with simple CurrentActorProvider via StaticListableBeanFactory
        var bf = new org.springframework.beans.factory.support.DefaultListableBeanFactory();
        bf.registerSingleton("actor", (CurrentActorProvider) () -> new Actor(10L, Set.of(RoleCodes.REPORTER), false));
        ActorAccessor accessor = new ActorAccessor(bf.getBeanProvider(CurrentActorProvider.class));

        OperationLogAspect aspect = new OperationLogAspect(
                accessor,
                writerProxy,
                new SensitiveDataMasker(),
                Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneOffset.UTC)
        );
        AspectJProxyFactory factory = new AspectJProxyFactory(new TargetService());
        factory.addAspect(aspect);
        TargetService proxy = factory.getProxy();

        assertThat(proxy.succeed(88L)).isEqualTo("ok-88");
        assertThatThrownBy(() -> proxy.failBusiness(89L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("biz-error-89");

        verify(writerProxy, times(2)).saveIndependently(any());
        assertThat(actorAccessor).isNotNull();
    }
}
