package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.projects.application.internal.ProjectCostService.CostPosting;
import za.co.handyflow.platform.projects.domain.enums.CostEntryType;
import za.co.handyflow.platform.projects.domain.enums.ProjectStatus;
import za.co.handyflow.platform.projects.domain.model.*;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TimeCostPosterTest {

    TenantId tenant = TenantId.generate();
    UUID projectId = UUID.randomUUID(), worker = UUID.randomUUID(), approver = UUID.randomUUID(), lineId = UUID.randomUUID();

    ProjectRepository projects = mock(ProjectRepository.class);
    ProjectResourceRepository resources = mock(ProjectResourceRepository.class);
    ProjectBudgetLineRepository lines = mock(ProjectBudgetLineRepository.class);
    ProjectCostService cost = mock(ProjectCostService.class);
    ProjectTimeEntryRepository timeRepo = mock(ProjectTimeEntryRepository.class);
    TimeCostPoster poster = new TimeCostPoster(projects, resources, lines, cost, timeRepo);

    Project project(ProjectStatus s) {
        Project p = mock(Project.class);
        when(p.getId()).thenReturn(projectId);
        when(p.getStatus()).thenReturn(s);
        when(projects.findByTenantAndId(tenant.getValue(), projectId)).thenReturn(Optional.of(p));
        return p;
    }

    TimeEntry entry() {
        return TimeEntry.create(tenant.getValue(), projectId, null, worker, "Thabo", LocalDate.now(), new BigDecimal("3.5"), "Shuttering", null, null);
    }

    void rate(String hourly) {
        ProjectResource r = mock(ProjectResource.class);
        when(r.getResourceType()).thenReturn("HUMAN");
        when(r.getResourceId()).thenReturn(worker);
        when(r.getHourlyRate()).thenReturn(new BigDecimal(hourly));
        when(resources.findByProject(projectId)).thenReturn(List.of(r));
    }

    void labourLine() {
        ProjectBudgetLine l = mock(ProjectBudgetLine.class);
        when(l.getId()).thenReturn(lineId);
        when(l.getCategory()).thenReturn("LABOUR");
        when(l.getSortOrder()).thenReturn(0);
        when(lines.findByProject(projectId)).thenReturn(List.of(l));
    }

    @Test void approvedTimeIsPostedAsActualLabourCost() {
        project(ProjectStatus.ACTIVE); rate("250"); labourLine();
        TimeEntry t = entry();
        assertEquals(TimeCostPoster.Outcome.POSTED, poster.postApproved(tenant, t, approver));
        ArgumentCaptor<CostPosting> c = ArgumentCaptor.forClass(CostPosting.class);
        verify(cost).post(eq(tenant), eq(projectId), c.capture());
        assertEquals(CostEntryType.ACTUAL, c.getValue().type());
        assertEquals(new BigDecimal("875.00"), c.getValue().amount());
        assertEquals(lineId, c.getValue().budgetLineId());
        assertEquals("TIME:" + t.getId() + ":approved", c.getValue().idempotencyKey());
    }

    @Test void noRateMeansNothingIsPosted() {
        project(ProjectStatus.ACTIVE); labourLine();
        when(resources.findByProject(projectId)).thenReturn(List.of());
        assertEquals(TimeCostPoster.Outcome.NO_RATE, poster.postApproved(tenant, entry(), approver));
        verify(cost, never()).post(any(), any(), any());
    }

    @Test void noLabourLineMeansNothingIsPosted() {
        project(ProjectStatus.ACTIVE); rate("250");
        when(lines.findByProject(projectId)).thenReturn(List.of());
        assertEquals(TimeCostPoster.Outcome.NO_LABOUR_LINE, poster.postApproved(tenant, entry(), approver));
        verify(cost, never()).post(any(), any(), any());
    }

    @Test void aClosedProjectIsNotCharged() {
        project(ProjectStatus.CLOSED);
        assertEquals(TimeCostPoster.Outcome.PROJECT_CLOSED, poster.postApproved(tenant, entry(), approver));
        verify(cost, never()).post(any(), any(), any());
    }

    @Test void backfillCostsOnlyApprovedEntries() {
        project(ProjectStatus.ACTIVE); rate("250"); labourLine();
        TimeEntry approved = entry(); approved.approve(approver);
        TimeEntry submitted = entry();
        when(timeRepo.findByProject(projectId)).thenReturn(List.of(approved, submitted));
        var counts = poster.backfill(tenant, projectId, approver);
        assertEquals(1, counts.get(TimeCostPoster.Outcome.POSTED));
        verify(cost, times(1)).post(eq(tenant), eq(projectId), any());
    }
}
