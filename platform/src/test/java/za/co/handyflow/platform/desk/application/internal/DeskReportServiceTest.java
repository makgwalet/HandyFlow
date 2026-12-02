package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.desk.dto.DeskReportDtos.Report;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Mocks only; no database. */
class DeskReportServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskUsageFacade usage = mock(DeskUsageFacade.class);
    DeskReportService service = new DeskReportService(jdbc, usage);
    TenantId tenant = TenantId.generate();

    void tier(boolean reporting) {
        when(usage.snapshot(tenant)).thenReturn(new DeskUsageFacade.Snapshot("2026-12", "PRO", false, false, List.of(),
                List.of(new DeskUsageFacade.Feature(DeskUsageFacade.FEATURE_ENTERPRISE_REPORTING, "Reporting", reporting))));
    }

    @Test
    void aBackwardsPeriodIsRefused() {
        assertThatThrownBy(() -> service.report(tenant, LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 1)))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));
        verifyNoInteractions(jdbc);
    }

    @Test
    void theBasicReportHasNoAdvancedPartOnALowerTier() {
        tier(false);
        Report r = service.report(tenant, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3));
        assertThat(r.advancedAvailable()).isFalse();
        assertThat(r.advanced()).isNull();
        assertThat(r.days()).hasSize(3);
        assertThat(r.createdPerDay()).containsExactly(0L, 0L, 0L);
        assertThat(r.ageing()).hasSize(4);
        assertThat(r.slaMetPercent()).isNull();
    }

    @Test
    void theAdvancedPartIsFilledOnTheEnterpriseTier() {
        tier(true);
        Report r = service.report(tenant, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3));
        assertThat(r.advancedAvailable()).isTrue();
        assertThat(r.advanced()).isNotNull();
    }

    @Test
    void theCsvNeedsTheFeature() {
        doThrow(new HandyFlowException("no", HttpStatus.FORBIDDEN, "DESK_FEATURE_NOT_IN_TIER"))
                .when(usage).requireFeature(tenant, DeskUsageFacade.FEATURE_ENTERPRISE_REPORTING);
        assertThatThrownBy(() -> service.csv(tenant, null, null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_FEATURE_NOT_IN_TIER"));
        verifyNoInteractions(jdbc);
    }

    @Test
    void theCsvAlwaysStartsWithItsHeader() {
        String csv = service.csv(tenant, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3));
        assertThat(csv).startsWith("Ticket,Type,Subject,Status");
        assertThat(csv).endsWith("\r\n");
    }
}
