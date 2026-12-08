package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DefectRulesTest {
    private FleetIssue issue(IssueSeverity sev) {
        return FleetIssue.manual(TenantId.of(UUID.randomUUID()), UUID.randomUUID(), "Tyres — tread depth", null, sev, null);
    }

    @Test
    void openCriticalDefectBlocks() {
        assertThat(DefectRules.problem(List.of(issue(IssueSeverity.CRITICAL)))).contains("Tyres — tread depth").contains("safety defect");
    }

    @Test
    void lowerSeveritiesDoNotBlock() {
        assertThat(DefectRules.problem(List.of(issue(IssueSeverity.HIGH), issue(IssueSeverity.MEDIUM), issue(IssueSeverity.LOW)))).isNull();
        assertThat(DefectRules.problem(List.of())).isNull();
    }

    @Test
    void resolvedOrDismissedLiftsTheBlock() {
        FleetIssue a = issue(IssueSeverity.CRITICAL);
        a.changeStatus(IssueStatus.RESOLVED, "Tyres replaced", null);
        FleetIssue b = issue(IssueSeverity.CRITICAL);
        b.changeStatus(IssueStatus.DISMISSED, "Confirmed by workshop foreman: cosmetic", null);
        assertThat(DefectRules.problem(List.of(a, b))).isNull();
    }

    @Test
    void inProgressStillBlocks() {
        FleetIssue a = issue(IssueSeverity.CRITICAL);
        a.changeStatus(IssueStatus.IN_PROGRESS, null, null);
        assertThat(DefectRules.problem(List.of(a))).isNotNull();
    }
}
