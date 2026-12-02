package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreJobCost;
import za.co.handyflow.platform.creative.domain.model.CreTask;
import za.co.handyflow.platform.creative.domain.model.CreTimeEntry;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.JobCostRequest;
import za.co.handyflow.platform.creative.dto.TimeEntryRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeCostingServiceTest {

    @Mock private CreTimeEntryRepository timeRepo;
    @Mock private CreJobCostRepository costRepo;
    @Mock private CreTaskRepository taskRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private CreScopeChangeRepository scopeRepo;
    @Mock private CreFreelancerEntryRepository freelancerRepo;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private final List<CreTimeEntry> time = new ArrayList<>();
    private final List<CreJobCost> costs = new ArrayList<>();
    private final List<CreTask> tasks = new ArrayList<>();
    private BigDecimal freelancer = BigDecimal.ZERO;

    private CreativeCostingService service() {
        lenient().when(timeRepo.findByJobIdOrderByWorkDateDescCreatedAtDesc(any())).thenAnswer(i -> List.copyOf(time));
        lenient().when(costRepo.findByJobIdOrderByCostDateDescCreatedAtDesc(any())).thenAnswer(i -> List.copyOf(costs));
        lenient().when(scopeRepo.findByJobIdOrderByCreatedAtDesc(any())).thenAnswer(i -> List.<za.co.handyflow.platform.creative.domain.model.CreScopeChange>of());
        lenient().when(freelancerRepo.approvedCost(any(), any())).thenAnswer(i -> freelancer);
        lenient().when(taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenAnswer(i -> List.copyOf(tasks));
        return new CreativeCostingService(timeRepo, costRepo, taskRepo, jobRepo, scopeRepo, freelancerRepo, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private static TimeEntryRequest req(UUID task, String rate) {
        return new TimeEntryRequest(task, null, LocalDate.of(2026, 12, 1), new BigDecimal("2"), rate == null ? null : new BigDecimal(rate), null);
    }

    @Test @DisplayName("an entry with no rate takes the job's default rate; a named rate wins")
    void defaultRate() {
        CreativeCostingService s = service();
        CreJob j = job();
        j.setDefaultHourlyRate(new BigDecimal("350"));
        UUID me = UUID.randomUUID();
        s.addTime(MINE, j.getId(), req(null, null), me);
        s.addTime(MINE, j.getId(), req(null, "500"), me);
        ArgumentCaptor<CreTimeEntry> c = ArgumentCaptor.forClass(CreTimeEntry.class);
        verify(timeRepo, org.mockito.Mockito.times(2)).save(c.capture());
        assertThat(c.getAllValues().get(0).getHourlyRate()).isEqualByComparingTo("350");
        assertThat(c.getAllValues().get(1).getHourlyRate()).isEqualByComparingTo("500");
        assertThat(c.getAllValues().get(0).getUserId()).isEqualTo(me);
    }

    @Test @DisplayName("with no default and no rate the entry is saved unrated")
    void noRate() {
        CreativeCostingService s = service();
        CreJob j = job();
        s.addTime(MINE, j.getId(), req(null, null), UUID.randomUUID());
        ArgumentCaptor<CreTimeEntry> c = ArgumentCaptor.forClass(CreTimeEntry.class);
        verify(timeRepo).save(c.capture());
        assertThat(c.getValue().getHourlyRate()).isNull();
    }

    @Test @DisplayName("a task from another job is refused")
    void taskOfOtherJob() {
        CreativeCostingService s = service();
        CreJob j = job();
        CreTask other = CreTask.create(MINE, UUID.randomUUID(), null, "x", null, null, null, null, 0, UUID.randomUUID());
        when(taskRepo.findById(other.getId())).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> s.addTime(MINE, j.getId(), req(other.getId(), null), UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        verify(timeRepo, never()).save(any());
    }

    @Test @DisplayName("a cancelled job refuses time and costs with 409")
    void closed() {
        CreativeCostingService s = service();
        CreJob j = job();
        j.cancel();
        assertThatThrownBy(() -> s.addTime(MINE, j.getId(), req(null, null), UUID.randomUUID()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getErrorCode()).isEqualTo("CREATIVE_COSTING_CLOSED");
                });
        assertThatThrownBy(() -> s.addCost(MINE, j.getId(), new JobCostRequest("Stock", null, BigDecimal.TEN, LocalDate.now()), UUID.randomUUID()))
                .isInstanceOf(HandyFlowException.class);
        verify(costRepo, never()).save(any());
    }

    @Test @DisplayName("an update that names no rate keeps the rate the entry had")
    void updateKeepsRate() {
        CreativeCostingService s = service();
        CreJob j = job();
        j.setDefaultHourlyRate(new BigDecimal("999"));
        CreTimeEntry e = CreTimeEntry.create(MINE, j.getId(), null, UUID.randomUUID(), LocalDate.now(), BigDecimal.ONE, new BigDecimal("300"), null, UUID.randomUUID());
        when(timeRepo.findById(e.getId())).thenReturn(Optional.of(e));
        s.updateTime(MINE, j.getId(), e.getId(), req(null, null));
        assertThat(e.getHourlyRate()).isEqualByComparingTo("300");
        assertThat(e.getHours()).isEqualByComparingTo("2");
    }

    @Test @DisplayName("another job's time entry or cost is not found")
    void otherJobsRows() {
        CreativeCostingService s = service();
        CreJob j = job();
        CreTimeEntry e = CreTimeEntry.create(MINE, UUID.randomUUID(), null, null, LocalDate.now(), BigDecimal.ONE, null, null, null);
        CreJobCost c = CreJobCost.create(MINE, UUID.randomUUID(), "x", null, BigDecimal.ONE, LocalDate.now(), null);
        when(timeRepo.findById(e.getId())).thenReturn(Optional.of(e));
        when(costRepo.findById(c.getId())).thenReturn(Optional.of(c));
        assertThatThrownBy(() -> s.deleteTime(MINE, j.getId(), e.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.deleteCost(MINE, j.getId(), c.getId())).isInstanceOf(ResourceNotFoundException.class);
        verify(timeRepo, never()).delete(any());
        verify(costRepo, never()).delete(any());
    }

    @Test @DisplayName("another tenant's job is not found")
    void otherTenant() {
        CreativeCostingService s = service();
        UUID id = UUID.randomUUID();
        when(jobRepo.findByIdAndTenantId(id, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.get(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("the summary uses the quote as revenue and sums task estimates")
    void summary() {
        CreativeCostingService s = service();
        CreJob j = job();
        j.setDefaultHourlyRate(new BigDecimal("100"));
        tasks.add(CreTask.create(MINE, j.getId(), null, "a", null, null, null, new BigDecimal("8"), 0, null));
        s.addTime(MINE, j.getId(), req(null, null), UUID.randomUUID());
        ArgumentCaptor<CreTimeEntry> c = ArgumentCaptor.forClass(CreTimeEntry.class);
        verify(timeRepo).save(c.capture());
        time.add(c.getValue());
        var r = s.get(MINE, j.getId());
        assertThat(r.summary().estimatedHours()).isEqualByComparingTo("8");
        assertThat(r.summary().timeCost()).isEqualByComparingTo("200");
        assertThat(r.time()).hasSize(1);
        assertThat(r.time().get(0).cost()).isEqualByComparingTo("200");
        assertThat(r.editable()).isTrue();
    }

    @Test @DisplayName("approved freelancer cost is part of the total cost and comes off the margin; the job has revenue 25000, staff 4000, freelancer 5000, other 2000")
    void freelancerCostInMargin() {
        CreativeCostingService s = service();
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, new BigDecimal("25000"), null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        time.add(CreTimeEntry.create(MINE, j.getId(), null, UUID.randomUUID(), LocalDate.of(2026, 12, 1), new BigDecimal("10"), new BigDecimal("400"), null, UUID.randomUUID()));
        costs.add(CreJobCost.create(MINE, j.getId(), "Stock images", null, new BigDecimal("2000"), LocalDate.of(2026, 12, 1), UUID.randomUUID()));
        freelancer = new BigDecimal("5000.00");

        var r = s.get(MINE, j.getId());

        assertThat(r.summary().timeCost()).isEqualByComparingTo("4000");
        assertThat(r.summary().freelancerCost()).isEqualByComparingTo("5000");
        assertThat(r.summary().otherCost()).isEqualByComparingTo("2000");
        assertThat(r.summary().totalCost()).isEqualByComparingTo("11000");
        assertThat(r.summary().margin()).isEqualByComparingTo("14000");
    }

    @Test @DisplayName("time marked non-billable still costs, but is counted apart from billable hours")
    void nonBillableHours() {
        CreativeCostingService s = service();
        CreJob j = job();
        UUID me = UUID.randomUUID();
        s.addTime(MINE, j.getId(), req(null, "100"), me);
        s.addTime(MINE, j.getId(), new TimeEntryRequest(null, null, LocalDate.of(2026, 12, 1), new BigDecimal("3"), new BigDecimal("100"), "internal review", false), me);
        ArgumentCaptor<CreTimeEntry> saved = ArgumentCaptor.forClass(CreTimeEntry.class);
        verify(timeRepo, org.mockito.Mockito.times(2)).save(saved.capture());
        time.addAll(saved.getAllValues());

        var r = s.get(MINE, j.getId());

        assertThat(r.summary().billableHours()).isEqualByComparingTo("2");
        assertThat(r.summary().nonBillableHours()).isEqualByComparingTo("3");
        assertThat(r.summary().timeCost()).isEqualByComparingTo("500");
    }
}
