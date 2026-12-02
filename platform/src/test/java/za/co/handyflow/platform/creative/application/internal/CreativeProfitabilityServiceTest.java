package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerEntryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobCostRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeProfitabilityServiceTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreTimeEntryRepository timeRepo;
    @Mock private CreJobCostRepository costRepo;
    @Mock private CreScopeChangeRepository scopeRepo;
    @Mock private CreFreelancerEntryRepository freelancerRepo;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeProfitabilityService service() {
        lenient().when(timeRepo.sumsByJob(MINE)).thenReturn(List.of());
        lenient().when(costRepo.sumsByJob(MINE)).thenReturn(List.of());
        lenient().when(scopeRepo.approvedByJob(MINE)).thenReturn(List.of());
        lenient().when(freelancerRepo.approvedCostByJob(MINE)).thenReturn(List.of());
        return new CreativeProfitabilityService(jobRepo, timeRepo, costRepo, scopeRepo, freelancerRepo);
    }

    private CreJob job(String client, String quoted) {
        CreJob j = CreJob.create(MINE, null, client, null, "Logo", "LOGO", null, null, null, null, null, new BigDecimal(quoted), null, null, UUID.randomUUID());
        return j;
    }

    @Test @DisplayName("revenue is the quote plus approved scope changes; cost is rated time plus other costs; unrated hours are counted separately")
    void combinesSources() {
        CreativeProfitabilityService s = service();
        CreJob j = job("Acme", "1000");
        when(jobRepo.findForReport(eq(MINE), any(Instant.class), any(Instant.class), any(Pageable.class))).thenReturn(List.of(j));
        when(timeRepo.sumsByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("12.5"), new BigDecimal("3000"), new BigDecimal("2")}));
        when(costRepo.sumsByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("250")}));
        when(scopeRepo.approvedByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("500")}));

        var r = s.report(MINE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 1), "client");

        assertThat(r.groupBy()).isEqualTo("CLIENT");
        assertThat(r.total().revenue()).isEqualByComparingTo("1500");
        assertThat(r.total().cost()).isEqualByComparingTo("3250");
        assertThat(r.total().margin()).isEqualByComparingTo("-1750");
        assertThat(r.total().hours()).isEqualByComparingTo("12.5");
        assertThat(r.total().unratedHours()).isEqualByComparingTo("2");
        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().get(0).lossMaking()).isTrue();
        assertThat(r.truncated()).isFalse();
    }

    @Test @DisplayName("the period is read as whole days in South African time, end day included")
    void period() {
        CreativeProfitabilityService s = service();
        when(jobRepo.findForReport(eq(MINE), any(Instant.class), any(Instant.class), any(Pageable.class))).thenReturn(List.of());

        s.report(MINE, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), null);

        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> to = ArgumentCaptor.forClass(Instant.class);
        verify(jobRepo).findForReport(eq(MINE), from.capture(), to.capture(), any(Pageable.class));
        assertThat(from.getValue()).isEqualTo(Instant.parse("2026-02-28T22:00:00Z"));
        assertThat(to.getValue()).isEqualTo(Instant.parse("2026-03-31T22:00:00Z"));
    }

    @Test @DisplayName("with no dates the report covers the last 12 months")
    void defaults() {
        CreativeProfitabilityService s = service();
        when(jobRepo.findForReport(eq(MINE), any(Instant.class), any(Instant.class), any(Pageable.class))).thenReturn(List.of());
        var r = s.report(MINE, null, null, null);
        assertThat(r.to()).isNotNull();
        assertThat(r.from()).isEqualTo(r.to().minusMonths(12));
    }

    @Test @DisplayName("a reversed or over-long range and an unknown grouping are refused with 400")
    void validation() {
        CreativeProfitabilityService s = service();
        assertThatThrownBy(() -> s.report(MINE, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrorCode()).isEqualTo("CREATIVE_REPORT_RANGE");
                });
        assertThatThrownBy(() -> s.report(MINE, LocalDate.of(2015, 1, 1), LocalDate.of(2026, 1, 1), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_REPORT_RANGE"));
        assertThatThrownBy(() -> s.report(MINE, null, null, "bogus"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_REPORT_GROUP"));
    }

    @Test @DisplayName("a report that reads the maximum number of jobs says it was cut off")
    void truncated() {
        CreativeProfitabilityService s = service();
        List<CreJob> many = new java.util.ArrayList<>();
        for (int i = 0; i < CreativeProfitabilityService.JOB_LIMIT; i++) many.add(job("C" + i, "1"));
        when(jobRepo.findForReport(eq(MINE), any(Instant.class), any(Instant.class), any(Pageable.class))).thenReturn(many);
        assertThat(s.report(MINE, null, null, "type").truncated()).isTrue();
    }

    @Test @DisplayName("approved freelancer cost is part of a job's cost in the report")
    void includesFreelancerCost() {
        CreativeProfitabilityService s = service();
        CreJob j = job("Acme", "25000");
        when(jobRepo.findForReport(eq(MINE), any(Instant.class), any(Instant.class), any(Pageable.class))).thenReturn(List.of(j));
        when(timeRepo.sumsByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("10"), new BigDecimal("4000"), BigDecimal.ZERO}));
        when(costRepo.sumsByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("2000")}));
        when(freelancerRepo.approvedCostByJob(MINE)).thenReturn(List.<Object[]>of(new Object[]{j.getId(), new BigDecimal("5000")}));

        var r = s.report(MINE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 1), "job");

        assertThat(r.total().cost()).isEqualByComparingTo("11000");
        assertThat(r.total().freelancerCost()).isEqualByComparingTo("5000");
        assertThat(r.total().margin()).isEqualByComparingTo("14000");
    }
}
