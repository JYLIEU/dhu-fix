package com.dhu.fix.modules.sla;

import com.dhu.fix.common.actor.ActorAccessor;
import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.exception.GlobalExceptionHandler;
import com.dhu.fix.modules.sla.contracts.SlaDeadline;
import com.dhu.fix.modules.sla.controller.SlaAdminController;
import com.dhu.fix.modules.sla.dto.SlaRuleUpdateRequest;
import com.dhu.fix.modules.sla.entity.SlaRule;
import com.dhu.fix.modules.sla.mapper.SlaRuleMapper;
import com.dhu.fix.modules.sla.service.SlaAdminService;
import com.dhu.fix.modules.sla.service.impl.SlaRuleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class SlaRuleServiceVersionTest {
    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
    private static final Actor SYS = new Actor(1L, Set.of("SYS_ADMIN"), false);
    private static final Actor LOGISTICS = new Actor(2L, Set.of("LOGISTICS_ADMIN"), false);
    private static final Actor REPORTER = new Actor(3L, Set.of("REPORTER"), false);
    private static final SlaRuleUpdateRequest REQUEST = new SlaRuleUpdateRequest("NORMAL", 45, 180);

    @Mock SlaRuleMapper mapper;
    @Mock PlatformTransactionManager transactionManager;
    @Mock TransactionStatus transaction;
    @Mock SlaAdminService controllerService;
    @Mock ActorAccessor actorAccessor;

    private SlaRuleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SlaRuleServiceImpl(mapper, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void newVersionLocksDisablesInsertsAndLeavesPreviouslyResolvedSnapshotIntact() {
        SlaRule old = new SlaRule();
        old.setId(1L);
        old.setPriority("NORMAL");
        old.setVersion(1);
        old.setAcceptMinutes(15);
        old.setRepairMinutes(90);
        old.setEnabled(true);
        AtomicReference<SlaRule> current = new AtomicReference<>(old);
        when(mapper.selectLatestEnabledByPriority("NORMAL")).thenAnswer(ignored -> current.get());
        when(mapper.selectMaxVersionForUpdate("NORMAL")).thenReturn(1);
        when(mapper.insert(any(SlaRule.class))).thenAnswer(call -> {
            SlaRule next = call.getArgument(0);
            next.setId(2L);
            current.set(next);
            return 1;
        });

        SlaDeadline prior = service.resolve("NORMAL", "ACCEPT", NOW);
        var published = service.publishNewVersion(REQUEST, SYS);
        assertThat(published.version()).isEqualTo(2);
        assertThat(published.enabled()).isTrue();
        assertThat(published.createdAt()).isEqualTo(NOW);
        assertThat(prior).isEqualTo(new SlaDeadline(NOW.plusSeconds(900), 1));
        assertThat(service.resolve("NORMAL", "ACCEPT", NOW)).isEqualTo(new SlaDeadline(NOW.plusSeconds(2700), 2));
        assertThat(service.resolve("NORMAL", "REPAIR", NOW)).isEqualTo(new SlaDeadline(NOW.plusSeconds(10800), 2));
        InOrder publishOrder = inOrder(mapper);
        publishOrder.verify(mapper).selectMaxVersionForUpdate("NORMAL");
        publishOrder.verify(mapper).disableAllByPriority("NORMAL", NOW);
        publishOrder.verify(mapper).insert(any(SlaRule.class));
    }

    @Test
    void logisticsCanListButCannotPublishAndReporterCannotList() {
        when(mapper.selectList("NORMAL", true)).thenReturn(List.of());
        assertThat(service.listRules("NORMAL", true, LOGISTICS)).isEmpty();
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.publishNewVersion(REQUEST, LOGISTICS))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(403));
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> service.listRules("NORMAL", true, REPORTER))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(403));
        verify(mapper, never()).selectMaxVersionForUpdate(any());
        verify(mapper, never()).disableAllByPriority(any(), any());
    }

    @Test
    void failedInsertRollsBackPublishTransactionAfterDisablingPreviousRules() {
        when(transactionManager.getTransaction(any())).thenReturn(transaction);
        when(mapper.selectMaxVersionForUpdate("NORMAL")).thenReturn(1);
        when(mapper.insert(any(SlaRule.class))).thenThrow(new DuplicateKeyException("published concurrently"));
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        SlaRuleServiceImpl transactional = (SlaRuleServiceImpl) factory.getProxy();

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> transactional.publishNewVersion(REQUEST, SYS))
                .satisfies(error -> assertThat(error.getCode()).isEqualTo(409));
        InOrder steps = inOrder(transactionManager, mapper);
        steps.verify(transactionManager).getTransaction(any());
        steps.verify(mapper).disableAllByPriority("NORMAL", NOW);
        steps.verify(mapper).insert(any(SlaRule.class));
        steps.verify(transactionManager).rollback(transaction);
        verify(transactionManager, never()).commit(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "1.5", "1.0", "1e1", "null", "\"\"", "\"15\"", "2147483648"})
    void invalidRuleInputsAreRejectedBeforeTheServiceCanWrite(String invalid) throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new SlaAdminController(actorAccessor, controllerService))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        for (String body : List.of(
                "{\"priority\":\"NORMAL\",\"acceptMinutes\":%s,\"repairMinutes\":10}".formatted(invalid),
                "{\"priority\":\"NORMAL\",\"acceptMinutes\":10,\"repairMinutes\":%s}".formatted(invalid))) {
            mvc.perform(put("/api/admin/sla-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(actorAccessor, controllerService, mapper);
    }

    @Test
    void missingMinutesAndInvalidPriorityAreRejected() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new SlaAdminController(actorAccessor, controllerService))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        for (String body : List.of(
                "{\"priority\":\"NORMAL\",\"repairMinutes\":10}",
                "{\"priority\":\"UNKNOWN\",\"acceptMinutes\":20,\"repairMinutes\":10}")) {
            mvc.perform(put("/api/admin/sla-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(actorAccessor, controllerService, mapper);
    }

    @Test
    void exactIntegerLimitsArePassedToTheServiceWithoutCoercion() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new SlaAdminController(actorAccessor, controllerService))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        when(actorAccessor.requireActor()).thenReturn(SYS);
        mvc.perform(put("/api/admin/sla-rules").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"priority\":\"NORMAL\",\"acceptMinutes\":1,\"repairMinutes\":2147483647}"))
                .andExpect(status().isOk());
        verify(controllerService).publishNewVersion(new SlaRuleUpdateRequest("NORMAL", 1, Integer.MAX_VALUE), SYS);
    }
}
