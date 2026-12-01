package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreMilestone;
import za.co.handyflow.platform.creative.domain.model.CreTask;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreMilestoneRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTaskRepository;
import za.co.handyflow.platform.creative.dto.MilestoneRequest;
import za.co.handyflow.platform.creative.dto.TaskRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativePlanServiceTest {

    @Mock private CreMilestoneRepository milestoneRepo;
    @Mock private CreTaskRepository taskRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private final List<CreMilestone> milestones = new ArrayList<>();
    private final List<CreTask> tasks = new ArrayList<>();

    private CreativePlanService service() {
        org.mockito.Mockito.lenient().when(milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenAnswer(i -> List.copyOf(milestones));
        org.mockito.Mockito.lenient().when(taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenAnswer(i -> List.copyOf(tasks));
        return new CreativePlanService(milestoneRepo, taskRepo, jobRepo, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private static MilestoneRequest ms(String t) { return new MilestoneRequest(t, null); }
    private static TaskRequest task(UUID milestoneId, String t) { return new TaskRequest(milestoneId, t, null, null, null, null); }

    @Test @DisplayName("progress is done tasks over all tasks, and 0 when there are none")
    void progress() {
        assertThat(CrePlanRules.progressPercent(0, 0)).isZero();
        assertThat(CrePlanRules.progressPercent(1, 3)).isEqualTo(33);
        assertThat(CrePlanRules.progressPercent(2, 3)).isEqualTo(67);
        assertThat(CrePlanRules.progressPercent(3, 3)).isEqualTo(100);
    }

    @Test @DisplayName("a delivered, invoiced or cancelled job's plan is read-only")
    void editable() {
        assertThat(CrePlanRules.planEditable("IN_PROGRESS")).isTrue();
        assertThat(CrePlanRules.planEditable("DELIVERED")).isFalse();
        assertThat(CrePlanRules.planEditable("INVOICED")).isFalse();
        assertThat(CrePlanRules.planEditable("CANCELLED")).isFalse();
    }

    @Test @DisplayName("adding a milestone and a task under it shows in the plan")
    void addAndRead() {
        CreJob j = job();
        CreativePlanService s = service();
        org.mockito.Mockito.when(milestoneRepo.save(any())).thenAnswer(i -> { milestones.add(i.getArgument(0)); return i.getArgument(0); });
        org.mockito.Mockito.when(taskRepo.save(any())).thenAnswer(i -> { tasks.add(i.getArgument(0)); return i.getArgument(0); });

        s.addMilestone(MINE, j.getId(), ms("Concepts"), UUID.randomUUID());
        UUID mid = milestones.get(0).getId();
        when(milestoneRepo.findById(mid)).thenReturn(Optional.of(milestones.get(0)));
        var plan = s.addTask(MINE, j.getId(), task(mid, "Sketch three ideas"), UUID.randomUUID());

        assertThat(plan.milestones()).hasSize(1);
        assertThat(plan.milestones().get(0).tasks()).hasSize(1);
        assertThat(plan.looseTasks()).isEmpty();
        assertThat(plan.totalTasks()).isEqualTo(1);
        assertThat(plan.editable()).isTrue();
    }

    @Test @DisplayName("a milestone cannot be completed while one of its tasks is open, and can be once all are done")
    void completeMilestone() {
        CreJob j = job();
        CreMilestone m = CreMilestone.create(MINE, j.getId(), "Concepts", null, 0, null);
        milestones.add(m);
        CreTask t = CreTask.create(MINE, j.getId(), m.getId(), "Sketch", null, null, null, null, 0, null);
        tasks.add(t);
        when(milestoneRepo.findById(m.getId())).thenReturn(Optional.of(m));
        CreativePlanService s = service();

        assertThatThrownBy(() -> s.completeMilestone(MINE, j.getId(), m.getId()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(m.isDone()).isFalse();

        t.setStatus("DONE");
        s.completeMilestone(MINE, j.getId(), m.getId());
        assertThat(m.isDone()).isTrue();
    }

    @Test @DisplayName("a task cannot be put in another job's milestone, or in a finished one")
    void milestoneChecks() {
        CreJob j = job();
        CreMilestone foreign = CreMilestone.create(MINE, UUID.randomUUID(), "Elsewhere", null, 0, null);
        when(milestoneRepo.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        CreMilestone done = CreMilestone.create(MINE, j.getId(), "Done", null, 0, null);
        done.complete();
        when(milestoneRepo.findById(done.getId())).thenReturn(Optional.of(done));
        CreativePlanService s = service();

        assertThatThrownBy(() -> s.addTask(MINE, j.getId(), task(foreign.getId(), "x"), null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.addTask(MINE, j.getId(), task(done.getId(), "x"), null)).isInstanceOf(HandyFlowException.class);
        verify(taskRepo, never()).save(any());
    }

    @Test @DisplayName("a milestone with tasks cannot be deleted")
    void deleteMilestoneWithTasks() {
        CreJob j = job();
        CreMilestone m = CreMilestone.create(MINE, j.getId(), "Concepts", null, 0, null);
        milestones.add(m);
        tasks.add(CreTask.create(MINE, j.getId(), m.getId(), "Sketch", null, null, null, null, 0, null));
        when(milestoneRepo.findById(m.getId())).thenReturn(Optional.of(m));
        CreativePlanService s = service();

        assertThatThrownBy(() -> s.deleteMilestone(MINE, j.getId(), m.getId())).isInstanceOf(HandyFlowException.class);
        verify(milestoneRepo, never()).delete(any());
    }

    @Test @DisplayName("the plan of a delivered job cannot be changed")
    void closedJob() {
        CreJob j = job();
        j.startWork(); j.sendForApproval(); j.markApproved(); j.markDelivered();
        CreativePlanService s = service();
        assertThatThrownBy(() -> s.addMilestone(MINE, j.getId(), ms("Late"), null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> s.addTask(MINE, j.getId(), task(null, "Late"), null)).isInstanceOf(HandyFlowException.class);
    }

    @Test @DisplayName("an unknown task status is a 400; a task from another job is not found")
    void taskStatusChecks() {
        CreJob j = job();
        CreTask other = CreTask.create(MINE, UUID.randomUUID(), null, "Elsewhere", null, null, null, null, 0, null);
        when(taskRepo.findById(other.getId())).thenReturn(Optional.of(other));
        CreativePlanService s = service();

        assertThatThrownBy(() -> s.setTaskStatus(MINE, j.getId(), other.getId(), "FLYING"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> s.setTaskStatus(MINE, j.getId(), other.getId(), "DONE")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("a task inside a finished milestone cannot be reopened until the milestone is")
    void reopenTaskInDoneMilestone() {
        CreJob j = job();
        CreMilestone m = CreMilestone.create(MINE, j.getId(), "Concepts", null, 0, null);
        CreTask t = CreTask.create(MINE, j.getId(), m.getId(), "Sketch", null, null, null, null, 0, null);
        t.setStatus("DONE");
        m.complete();
        milestones.add(m); tasks.add(t);
        when(taskRepo.findById(t.getId())).thenReturn(Optional.of(t));
        when(milestoneRepo.findById(m.getId())).thenReturn(Optional.of(m));
        CreativePlanService s = service();

        assertThatThrownBy(() -> s.setTaskStatus(MINE, j.getId(), t.getId(), "TODO")).isInstanceOf(HandyFlowException.class);
        assertThat(t.isDone()).isTrue();

        s.reopenMilestone(MINE, j.getId(), m.getId());
        s.setTaskStatus(MINE, j.getId(), t.getId(), "TODO");
        assertThat(t.isDone()).isFalse();
        assertThat(t.getCompletedAt()).isNull();
    }
}
