package za.co.handyflow.platform.tasks.domain.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TasksApprovalRulesTest {
    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BOSS = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    void anApproverMustBeAnActiveUserAndNotTheAssignee() {
        assertThat(TasksApprovalRules.setApproverProblem("TODO", ME, BOSS, true)).isNull();
        assertThat(TasksApprovalRules.setApproverProblem("TODO", ME, BOSS, false)).isEqualTo("That person was not found among the active users of this company.");
        assertThat(TasksApprovalRules.setApproverProblem("IN_PROGRESS", ME, ME, true)).isEqualTo("The approver cannot be the person the task is assigned to.");
        assertThat(TasksApprovalRules.setApproverProblem("TODO", null, BOSS, true)).isNull();
    }

    @Test
    void clearingTheApproverNeedsNoUserButAFinishedTaskIsLeftAlone() {
        assertThat(TasksApprovalRules.setApproverProblem("TODO", ME, null, false)).isNull();
        assertThat(TasksApprovalRules.setApproverProblem("DONE", ME, null, false)).isEqualTo("This task is already finished, so its approver cannot be changed.");
        assertThat(TasksApprovalRules.setApproverProblem("CANCELLED", ME, BOSS, true)).isEqualTo("This task is already finished, so its approver cannot be changed.");
    }

    @Test
    void theApproverCannotBeGivenTheTaskEither() {
        assertThat(TasksApprovalRules.assigneeProblem(BOSS, BOSS)).isNotNull();
        assertThat(TasksApprovalRules.assigneeProblem(BOSS, ME)).isNull();
        assertThat(TasksApprovalRules.assigneeProblem(null, ME)).isNull();
        assertThat(TasksApprovalRules.assigneeProblem(BOSS, null)).isNull();
    }

    @Test
    void withoutAnApproverNothingChanges() {
        assertThat(TasksApprovalRules.mayComplete(null, ME, false)).isTrue();
        assertThat(TasksApprovalRules.mayComplete(null, null, false)).isTrue();
    }

    @Test
    void withAnApproverOnlyThemOrATasksAdminMayFinish() {
        assertThat(TasksApprovalRules.mayComplete(BOSS, BOSS, false)).isTrue();
        assertThat(TasksApprovalRules.mayComplete(BOSS, ME, false)).isFalse();
        assertThat(TasksApprovalRules.mayComplete(BOSS, OTHER, false)).isFalse();
        assertThat(TasksApprovalRules.mayComplete(BOSS, ME, true)).isTrue();
        assertThat(TasksApprovalRules.mayComplete(BOSS, null, false)).isFalse();
        assertThat(TasksApprovalRules.mayCompleteProblem("Thandi Zulu")).isEqualTo("This task needs sign-off by Thandi Zulu. Ask for approval instead.");
        assertThat(TasksApprovalRules.mayCompleteProblem(null)).isEqualTo("This task needs sign-off by its approver. Ask for approval instead.");
    }

    @Test
    void approvalCanOnlyBeRequestedWhenThereIsAnApproverAndTheTaskIsOpen() {
        assertThat(TasksApprovalRules.requestProblem(BOSS, "TODO")).isNull();
        assertThat(TasksApprovalRules.requestProblem(null, "TODO")).isEqualTo("This task has no approver. Choose one first.");
        assertThat(TasksApprovalRules.requestProblem(BOSS, "DONE")).isEqualTo("This task is already finished.");
        assertThat(TasksApprovalRules.requestProblem(null, "CANCELLED")).isEqualTo("This task is already finished.");
    }

    @Test
    void aDepartmentMustBeOneHrHoldsAndIsStoredAsHrSpellsIt() {
        List<String> known = List.of("Finance", "Human Resources");
        assertThat(TasksApprovalRules.canonicalDepartment("  finance ", known).orElse(null)).isEqualTo("Finance");
        assertThat(TasksApprovalRules.canonicalDepartment("HUMAN RESOURCES", known).orElse(null)).isEqualTo("Human Resources");
        assertThat(TasksApprovalRules.canonicalDepartment("Sales", known).isPresent()).isFalse();
        assertThat(TasksApprovalRules.canonicalDepartment(null, known).isPresent()).isFalse();
        assertThat(TasksApprovalRules.canonicalDepartment("  ", known).isPresent()).isFalse();
        assertThat(TasksApprovalRules.departmentProblem("Sales", known)).isEqualTo("That department was not found among the employees of this company.");
        assertThat(TasksApprovalRules.departmentProblem("Finance", known)).isNull();
        assertThat(TasksApprovalRules.departmentProblem("", known)).isNull();
        assertThat(TasksApprovalRules.departmentProblem(null, known)).isNull();
        assertThat(TasksApprovalRules.departmentProblem("x".repeat(100), List.of("x".repeat(100)))).isNull();
        assertThat(TasksApprovalRules.departmentProblem("x".repeat(101), known)).isEqualTo("The department name is too long.");
    }
}
