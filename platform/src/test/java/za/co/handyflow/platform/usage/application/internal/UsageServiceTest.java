package za.co.handyflow.platform.usage.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UsageServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    JdbcTemplate jdbc;
    UsageService service;
    String tier;
    Map<String, EntitlementSnapshot.Limit> limits = Map.of();

    private static EntitlementSnapshot.Limit limit(int value, boolean provisional) { return new EntitlementSnapshot.Limit(value, provisional); }

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new UsageService(jdbc, t -> new EntitlementSnapshot(t.getValue(), EntitlementState.ACTIVE, true, null, Map.of(), tier, limits, 1));
    }

    @SuppressWarnings("unchecked")
    private <T> void answer(String sqlStart, Class<T> type, T value) {
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.startsWith(sqlStart), eq(type), any(Object[].class)))
                .thenReturn(value == null ? List.of() : List.of(value));
    }

    @Test
    void withoutATierThereAreNoLimitsButTheCountsAreStillShown() {
        answer("SELECT count(*) FROM usage_events", Long.class, 12L);
        answer("SELECT count(*) FROM users", Long.class, 3L);
        answer("SELECT count(*) FROM user_invitations", Long.class, 1L);

        var s = service.snapshot(tenant, LocalDate.of(2026, 11, 5));

        assertThat(s.period()).isEqualTo("2026-11");
        assertThat(s.tier()).isNull();
        assertThat(s.invoices().used()).isEqualTo(12);
        assertThat(s.invoices().limit()).isNull();
        assertThat(s.invoices().level()).isEqualTo(UsageRules.NO_LIMIT);
        assertThat(s.seats().used()).isEqualTo(4);   // 3 active + 1 invitation holding a seat
        assertThat(s.activeUsers()).isEqualTo(3);
        assertThat(s.pendingInvitations()).isEqualTo(1);
    }

    @Test
    void aStarterBusinessAtFortyOfFiftyInvoicesIsNearItsLimit() {
        tier = "STARTER";
        limits = Map.of("INVOICES_ISSUED", limit(50, true), "SEATS", limit(5, false));
        answer("SELECT count(*) FROM usage_events", Long.class, 40L);
        answer("SELECT count(*) FROM users", Long.class, 5L);
        answer("SELECT count(*) FROM user_invitations", Long.class, 0L);

        var s = service.snapshot(tenant, LocalDate.of(2026, 11, 5));

        assertThat(s.limitsProvisional()).isTrue();
        assertThat(s.invoices().level()).isEqualTo(UsageRules.NEAR);
        assertThat(s.invoices().percent()).isEqualTo(80);
        assertThat(s.seats().level()).isEqualTo(UsageRules.AT_LIMIT);
    }

    @Test
    void quotesAreMeteredAgainstTheirOwnApprovedLimit() {
        tier = "STARTER";
        limits = Map.of("INVOICES_ISSUED", limit(50, false), "QUOTES_ISSUED", limit(100, false), "SEATS", limit(5, false));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.startsWith("SELECT count(*) FROM usage_events"), eq(Long.class), any(Object[].class)))
                .thenAnswer(inv -> List.of(java.util.Arrays.asList(inv.getArguments()).contains("QUOTES_ISSUED") ? 90L : 10L));
        answer("SELECT count(*) FROM users", Long.class, 1L);
        answer("SELECT count(*) FROM user_invitations", Long.class, 0L);

        var s = service.snapshot(tenant, LocalDate.of(2026, 11, 5));

        assertThat(s.limitsProvisional()).isFalse();
        assertThat(s.quotes().limit()).isEqualTo(100);
        assertThat(s.quotes().used()).isEqualTo(90);
        assertThat(s.quotes().level()).isEqualTo(UsageRules.CLOSE);
        assertThat(s.invoices().level()).isEqualTo(UsageRules.NONE);
    }

    @Test
    void theForecastWaitsThreeDaysAndNeverFallsBelowWhatWasUsed() {
        assertThat(UsageRules.forecast(10, 3, 30)).isNull();
        assertThat(UsageRules.forecast(10, 10, 30)).isEqualTo(30L);
        assertThat(UsageRules.forecast(10, 9, 31)).isEqualTo(35L);   // 34.4, rounded up
        assertThat(UsageRules.forecast(7, 31, 31)).isEqualTo(7L);
        assertThat(UsageRules.forecast(0, 20, 30)).isZero();
    }

    @Test
    void aMeterThatNobodyMeasuresHasNoNumber() {
        answer("SELECT count(*) FROM usage_events", Long.class, 9L);
        answer("SELECT count(*) FROM users", Long.class, 4L);
        answer("SELECT count(*) FROM user_invitations", Long.class, 0L);
        limits = Map.of("INVOICES_ISSUED", limit(50, false), "SEATS", limit(5, false));

        var m = service.meters(tenant, java.time.YearMonth.of(2027, 2), LocalDate.of(2027, 2, 14));
        assertThat(m.current()).isTrue();
        var byKey = m.lines().stream().collect(java.util.stream.Collectors.toMap(UsageService.MeterLine::key, l -> l));
        assertThat(byKey.get("STORAGE_MB").used()).isNull();
        assertThat(byKey.get("MESSAGES").used()).isNull();
        assertThat(byKey.get("ACTIVE_WORKERS").used()).isNull();
        assertThat(byKey.get("INVOICES_ISSUED").forecast()).isEqualTo(18L);
        assertThat(byKey.get("SEATS").percent()).isEqualTo(80);
        assertThat(byKey.get("SEATS").forecast()).isNull();

        var before = service.meters(tenant, java.time.YearMonth.of(2027, 1), LocalDate.of(2027, 2, 14));
        assertThat(before.lines().get(0).used()).isNull();   // nobody wrote down how many people there were
        assertThat(before.lines().get(2).forecast()).isNull();
    }
}
