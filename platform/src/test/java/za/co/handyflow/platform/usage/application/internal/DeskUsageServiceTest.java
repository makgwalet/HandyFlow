package za.co.handyflow.platform.usage.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Mocks only. The SQL itself is not run here. */
class DeskUsageServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskUsageService service = new DeskUsageService(jdbc);
    TenantId tenant = TenantId.generate();

    String tier = "STARTER";
    long tickets = 150, agents = 2, storageBytes = 0, articles = 4;
    Integer ticketLimit = 200, storageLimitMb = 1024;
    boolean featureOn = false;

    @SuppressWarnings({"unchecked", "rawtypes"})
    @BeforeEach
    void setUp() {
        when(jdbc.queryForList(anyString(), any(Class.class), any(Object[].class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            if (sql.contains("usage_tier")) return tier == null ? List.of() : List.of(tier);
            if (sql.contains("FROM usage_events")) return List.of(tickets);
            if (sql.contains("DISTINCT u.id")) return List.of(agents);
            if (sql.contains("desk_attachments")) return List.of(storageBytes);
            if (sql.contains("desk_kb_articles")) return List.of(articles);
            if (sql.contains("FROM tier_features")) return List.of(featureOn ? 1L : 0L);
            if (sql.contains("bool_or")) return List.of(true);
            if (sql.contains("limit_value")) {
                Object[] args = inv.getArguments();
                String metric = String.valueOf(args[args.length - 1]);
                if (metric.equals(DeskUsageRules.TICKETS)) return ticketLimit == null ? List.of() : List.of(ticketLimit);
                if (metric.equals(DeskUsageRules.STORAGE_MB)) return storageLimitMb == null ? List.of() : List.of(storageLimitMb);
                return List.of();
            }
            return List.of();
        });
    }

    private DeskUsageFacade.Meter meter(DeskUsageFacade.Snapshot s, String key) {
        return s.meters().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow();
    }

    @Test void snapshotShowsTicketsAgainstTheTierLimitWithAWarning() {
        tickets = 170; // 85%
        DeskUsageFacade.Snapshot s = service.snapshot(tenant);
        assertThat(s.tier()).isEqualTo("STARTER");
        assertThat(meter(s, DeskUsageRules.TICKETS).used()).isEqualTo(170);
        assertThat(meter(s, DeskUsageRules.TICKETS).percent()).isEqualTo(85);
        assertThat(meter(s, DeskUsageRules.TICKETS).level()).isEqualTo(UsageRules.NEAR);
        assertThat(s.limitsProvisional()).isTrue();
        assertThat(s.enforced()).isFalse();
    }

    @Test void unmeteredItemsAreListedButFlagged() {
        DeskUsageFacade.Snapshot s = service.snapshot(tenant);
        assertThat(meter(s, DeskUsageRules.AUTOMATIONS).metered()).isFalse();
        assertThat(meter(s, DeskUsageRules.API_CALLS).metered()).isFalse();
        assertThat(meter(s, DeskUsageRules.TICKETS).metered()).isTrue();
    }

    @Test void aCompanyWithNoTierHasNoLimitsAndEveryFeature() {
        tier = null;
        DeskUsageFacade.Snapshot s = service.snapshot(tenant);
        assertThat(meter(s, DeskUsageRules.TICKETS).limit()).isNull();
        assertThat(meter(s, DeskUsageRules.TICKETS).level()).isEqualTo(UsageRules.NO_LIMIT);
        assertThat(s.features()).allMatch(DeskUsageFacade.Feature::enabled);
    }

    @Test void storageIsReportedInWholeMegabytes() {
        storageBytes = 3L * 1024 * 1024 + 1;
        assertThat(meter(service.snapshot(tenant), DeskUsageRules.STORAGE_MB).used()).isEqualTo(4);
    }

    @Test void nothingIsRefusedWhileTheCapSwitchIsOff() {
        tickets = 5000;
        service.requireTicketCapacity(tenant);
        service.requireStorageCapacity(tenant, 10L * 1024 * 1024 * 1024);
    }

    @Test void whenSwitchedOnTheTicketCapRefusesTheNextTicketOnly() {
        ReflectionTestUtils.setField(service, "capEnabled", true);
        tickets = 199;
        service.requireTicketCapacity(tenant);
        tickets = 200;
        assertThatThrownBy(() -> service.requireTicketCapacity(tenant))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_TICKET_CAP_REACHED"));
    }

    @Test void aCompanyWithoutALimitIsNeverCapped() {
        ReflectionTestUtils.setField(service, "capEnabled", true);
        ticketLimit = null;
        tickets = 99999;
        service.requireTicketCapacity(tenant);
        tier = null;
        service.requireTicketCapacity(tenant);
    }

    @Test void theStorageCapRefusesAFileThatWouldPassTheLimit() {
        ReflectionTestUtils.setField(service, "capEnabled", true);
        storageBytes = 1023L * 1024 * 1024;
        service.requireStorageCapacity(tenant, 1024 * 1024);
        assertThatThrownBy(() -> service.requireStorageCapacity(tenant, 2L * 1024 * 1024))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_STORAGE_CAP_REACHED"));
    }

    @Test void theRolloutListLeavesOtherCompaniesUncapped() {
        ReflectionTestUtils.setField(service, "capEnabled", true);
        ReflectionTestUtils.setField(service, "rolloutTenants", "someone-else");
        tickets = 9999;
        service.requireTicketCapacity(tenant);
    }

    @Test void featuresFollowTheTier() {
        featureOn = false;
        assertThatThrownBy(() -> service.requireFeature(tenant, DeskUsageFacade.FEATURE_CHANGE_MANAGEMENT))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_FEATURE_NOT_IN_TIER"));
        featureOn = true;
        service.requireFeature(tenant, DeskUsageFacade.FEATURE_CHANGE_MANAGEMENT);
    }
}
