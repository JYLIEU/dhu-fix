package com.dhu.fix.modules.analytics;

import com.dhu.fix.common.contract.Actor;
import com.dhu.fix.common.contract.RoleCodes;
import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.common.result.PageResult;
import com.dhu.fix.modules.analytics.mapper.AnalyticsMapper;
import com.dhu.fix.modules.analytics.service.impl.AnalyticsServiceImpl;
import com.dhu.fix.modules.analytics.vo.CampusOptionVO;
import com.dhu.fix.modules.notification.spi.IdentityDirectoryGateway;
import com.dhu.fix.modules.system.dto.CatalogModels.Item;
import com.dhu.fix.modules.system.service.DictionaryCatalogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnalyticsCampusOptionsTest {

    private static final long USER_ID = 8L;
    private static final Item FIRST_CAMPUS = new Item(40L, null, 1, "第一校区", "ENABLED");
    private static final Item SECOND_CAMPUS = new Item(42L, null, 1, "第二校区", "ENABLED");
    private static final Item CHILD_LOCATION = new Item(41L, FIRST_CAMPUS.id(), 2, "教学楼", "ENABLED");

    private final IdentityDirectoryGateway directory = mock(IdentityDirectoryGateway.class);
    private final DictionaryCatalogService dictionary = mock(DictionaryCatalogService.class);
    private AnalyticsServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<IdentityDirectoryGateway> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(directory);
        service = new AnalyticsServiceImpl(mock(AnalyticsMapper.class), provider, dictionary, Clock.systemUTC());
    }

    @Test
    void systemAdminReceivesRootCampusesAcrossDictionaryPages() {
        givenPaginatedDictionary();
        assertThat(service.listCampusOptions(actor(RoleCodes.SYS_ADMIN))).containsExactly(
                new CampusOptionVO(FIRST_CAMPUS.id(), FIRST_CAMPUS.name()),
                new CampusOptionVO(SECOND_CAMPUS.id(), SECOND_CAMPUS.name()));
        verifyNoInteractions(directory);
    }

    @Test
    void logisticsAdminReceivesOnlyGrantedRootCampusesThatExistInTheDirectory() {
        when(directory.listCampusIds(USER_ID)).thenReturn(List.of(SECOND_CAMPUS.id(), CHILD_LOCATION.id(), 99L));
        givenPaginatedDictionary();
        assertThat(service.listCampusOptions(actor(RoleCodes.LOGISTICS_ADMIN))).containsExactly(
                new CampusOptionVO(SECOND_CAMPUS.id(), SECOND_CAMPUS.name()));
    }

    @Test
    void emptyGrantsAndOrdinaryRolesCannotReadTheDictionaryThroughThisEndpoint() {
        when(directory.listCampusIds(USER_ID)).thenReturn(List.of());
        assertThat(service.listCampusOptions(actor(RoleCodes.LOGISTICS_ADMIN))).isEmpty();
        for (String role : List.of(RoleCodes.REPORTER, RoleCodes.WORKER)) {
            assertThatThrownBy(() -> service.listCampusOptions(actor(role)))
                    .isInstanceOfSatisfying(BusinessException.class, failure -> assertThat(failure.getCode()).isEqualTo(403));
        }
        verifyNoInteractions(dictionary);
    }

    private void givenPaginatedDictionary() {
        when(dictionary.list("locations", null, "ENABLED", null, 1, 100)).thenReturn(
                PageResult.of(List.of(FIRST_CAMPUS, CHILD_LOCATION), 101, 1, 100));
        when(dictionary.list("locations", null, "ENABLED", null, 2, 100)).thenReturn(
                PageResult.of(List.of(SECOND_CAMPUS), 101, 2, 100));
    }

    private Actor actor(String role) {
        return new Actor(USER_ID, Set.of(role), false);
    }
}
