package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.creative.domain.model.CreRetainer;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerPeriodRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.dto.OverviewResponse;
import za.co.handyflow.platform.creative.dto.ProfitabilityResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeOverviewServiceTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreScopeChangeRepository scopeRepo;
    @Mock private CreRetainerRepository retainerRepo;
    @Mock private CreRetainerPeriodRepository periodRepo;
    @Mock private CreativeProfitabilityService profitability;

    private CreativeOverviewService service;
    private final TenantId tenant = TenantId.of(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        service = new CreativeOverviewService(jobRepo, scopeRepo, retainerRepo, periodRepo, profitability);
        lenient().when(periodRepo.findByTenantId(tenant)).thenReturn(List.of());
        lenient().when(retainerRepo.findByTenantIdOrderByCreatedAtDesc(tenant)).thenReturn(List.of());
    }

    private ProfitabilityResponse.Row row(String key, String label, String revenue, String cost, boolean loss) {
        BigDecimal r = new BigDecimal(revenue), c = new BigDecimal(cost);
        return new ProfitabilityResponse.Row(key, label, 1, 0, r, c, r.subtract(c), null, BigDecimal.ONE, BigDecimal.ZERO, loss);
    }

    @Test @DisplayName("Counts, retainer money and the worst loss-making jobs are put together")
    void overview() {
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        when(jobRepo.countOverdueFor(tenant, today)).thenReturn(3L);
        when(jobRepo.countDueBetween(tenant, today, today.plusDays(7))).thenReturn(4L);
        when(jobRepo.countAwaitingSince(eq(tenant), any())).thenReturn(2L);
        when(jobRepo.countByStatus(tenant, "IN_PROGRESS")).thenReturn(5L);
        when(jobRepo.countByStatus(tenant, "IN_REVISION")).thenReturn(1L);
        when(jobRepo.countByStatus(tenant, "AWAITING_APPROVAL")).thenReturn(6L);
        when(scopeRepo.countByTenantIdAndStatus(tenant, "PROPOSED")).thenReturn(7L);

        CreRetainer active = CreRetainer.create(tenant, UUID.randomUUID(), "Acme", "Retainer", new BigDecimal("10000"), null, null, today.minusMonths(2), null, null, null);
        CreRetainer ended = CreRetainer.create(tenant, UUID.randomUUID(), "Beta", "Old", new BigDecimal("5000"), null, null, today.minusMonths(6), today.minusMonths(5), null, null);
        when(retainerRepo.findByTenantIdOrderByCreatedAtDesc(tenant)).thenReturn(List.of(active, ended));

        UUID bad = UUID.randomUUID();
        when(profitability.report(eq(tenant), eq(today.minusDays(89)), eq(today), eq("JOB"))).thenReturn(new ProfitabilityResponse(today.minusDays(89), today, "JOB", false,
                row("total", "Total", "1000", "1500", true),
                List.of(row(bad.toString(), "Bad job", "100", "900", true), row(UUID.randomUUID().toString(), "Fine job", "900", "600", false))));

        OverviewResponse o = service.overview(tenant);
        assertThat(o.inProgress()).isEqualTo(6);
        assertThat(o.awaitingApproval()).isEqualTo(6);
        assertThat(o.awaitingApprovalOver7Days()).isEqualTo(2);
        assertThat(o.overdue()).isEqualTo(3);
        assertThat(o.dueNext7Days()).isEqualTo(4);
        assertThat(o.openScopeChanges()).isEqualTo(7);
        assertThat(o.activeRetainers()).isEqualTo(1);
        assertThat(o.retainerMonthlyFees()).isEqualByComparingTo("10000");
        assertThat(o.retainerMonthsToInvoice()).isGreaterThanOrEqualTo(2);
        assertThat(o.last90Days().margin()).isEqualByComparingTo("-500");
        assertThat(o.last90Days().lossMakingJobs()).hasSize(1);
        assertThat(o.last90Days().lossMakingJobs().get(0).id()).isEqualTo(bad);
    }
}
