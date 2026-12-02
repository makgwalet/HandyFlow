package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.*;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.TemplateRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreativeTemplateServiceTest {

    @Mock private CreJobTemplateRepository templateRepo;
    @Mock private CreTemplateItemRepository itemRepo;
    @Mock private CreMilestoneRepository milestoneRepo;
    @Mock private CreTaskRepository taskRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private AuditTrailFacade auditTrail;

    private CreativeTemplateService service;
    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID user = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new CreativeTemplateService(templateRepo, itemRepo, milestoneRepo, taskRepo, jobRepo, auditTrail);
        lenient().when(milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenReturn(List.of());
        lenient().when(taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenReturn(List.of());
        lenient().when(milestoneRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(taskRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private CreJob job(String status) {
        CreJob j = CreJob.create(tenant, null, "Acme", null, "Poster", "DESIGN", null, null, "NORMAL", null, null, null, null, null, user);
        if ("CANCELLED".equals(status)) j.cancel();
        when(jobRepo.findByIdAndTenantId(j.getId(), tenant)).thenReturn(Optional.of(j));
        return j;
    }

    @Test @DisplayName("Applying creates the stages and tasks with dates from the start date")
    void apply() {
        CreJob j = job("BRIEFING");
        CreJobTemplate t = CreJobTemplate.create(tenant, "Poster", null, null, user);
        when(templateRepo.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        when(itemRepo.findByTemplateIdOrderBySortOrderAsc(t.getId())).thenReturn(List.of(
                CreTemplateItem.create(tenant, t.getId(), "Design", "Concepts", new BigDecimal("4"), 2, 0),
                CreTemplateItem.create(tenant, t.getId(), null, "Kick-off", null, 0, 1)));

        int n = service.apply(tenant, t.getId(), j.getId(), LocalDate.of(2026, 12, 1), user);

        assertThat(n).isEqualTo(2);
        ArgumentCaptor<CreTask> tasks = ArgumentCaptor.forClass(CreTask.class);
        verify(taskRepo, times(2)).save(tasks.capture());
        assertThat(tasks.getAllValues()).extracting(CreTask::getDueDate).containsExactlyInAnyOrder(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 1));
        verify(milestoneRepo).save(any());
    }

    @Test @DisplayName("A closed job's plan is not changed")
    void closedJob() {
        CreJob j = job("CANCELLED");
        CreJobTemplate t = CreJobTemplate.create(tenant, "Poster", null, null, user);
        when(templateRepo.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        assertThatThrownBy(() -> service.apply(tenant, t.getId(), j.getId(), null, user))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
        verify(taskRepo, never()).save(any());
    }

    @Test @DisplayName("A template with no tasks is refused")
    void emptyTemplate() {
        when(templateRepo.countByTenantId(tenant)).thenReturn(0L);
        assertThatThrownBy(() -> service.create(tenant, new TemplateRequest("Empty", null, null, List.of()), user))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
        verify(templateRepo, never()).save(any());
    }

    @Test @DisplayName("Saving a job with no tasks as a template is refused")
    void fromEmptyJob() {
        CreJob j = job("BRIEFING");
        assertThatThrownBy(() -> service.fromJob(tenant, j.getId(), "Nothing", user)).isInstanceOf(HandyFlowException.class).hasMessageContaining("no tasks");
    }

    @Test @DisplayName("The template limit is enforced")
    void limit() {
        when(templateRepo.countByTenantId(tenant)).thenReturn(200L);
        assertThatThrownBy(() -> service.create(tenant, new TemplateRequest("One more", null, null, List.of(new TemplateRequest.Item(null, "A", null, null))), user))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
    }
}
