package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.desk.domain.model.DeskRecordRules.Facts;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeskRecordRulesTest {

    static final Instant START = Instant.parse("2026-12-10T20:00:00Z");
    static final Instant END = START.plusSeconds(3600);
    static final UUID ME = UUID.randomUUID(), BOSS = UUID.randomUUID();

    static Facts plain() { return new Facts(null, null, null, null, null, null, null, null, null, null, null, null, null, ME); }

    static Facts change(String type, String risk, Instant start, Instant end, String impl, String backout, String test, UUID approver) {
        return new Facts(null, null, null, null, null, type, risk, start, end, impl, backout, test, approver, ME);
    }

    @Test
    void recordsStartInTheRightStatus() {
        assertThat(DeskRecordRules.initialStatus("PROBLEM")).isEqualTo("NEW");
        assertThat(DeskRecordRules.initialStatus("CHANGE")).isEqualTo("DRAFT");
        assertThat(DeskRecordRules.initialStatus("MAJOR_INCIDENT")).isEqualTo("DECLARED");
        assertThat(DeskRecordRules.prefix("MAJOR_INCIDENT")).isEqualTo("MI");
    }

    @Test
    void aKnownErrorNeedsAWorkaroundAndAResolvedProblemNeedsCauseAndResolution() {
        assertThat(DeskRecordRules.transitionProblem("PROBLEM", "INVESTIGATING", "KNOWN_ERROR", plain())).contains("workaround");
        Facts withWorkaround = new Facts(null, "Restart the spooler", null, null, null, null, null, null, null, null, null, null, null, ME);
        assertThat(DeskRecordRules.transitionProblem("PROBLEM", "INVESTIGATING", "KNOWN_ERROR", withWorkaround)).isNull();
        assertThat(DeskRecordRules.transitionProblem("PROBLEM", "INVESTIGATING", "RESOLVED", plain())).isNotNull();
        Facts solved = new Facts("Bad driver", null, "Updated driver", null, null, null, null, null, null, null, null, null, null, ME);
        assertThat(DeskRecordRules.transitionProblem("PROBLEM", "INVESTIGATING", "RESOLVED", solved)).isNull();
    }

    @Test
    void aStatusThatIsNotNextIsRefused() {
        assertThat(DeskRecordRules.transitionProblem("PROBLEM", "NEW", "CLOSED", plain())).isNotNull();
        assertThat(DeskRecordRules.allowedNext("PROBLEM", "NEW")).contains("INVESTIGATING");
    }

    @Test
    void aMajorIncidentNeedsAResolutionThenAReviewBeforeItCloses() {
        assertThat(DeskRecordRules.transitionProblem("MAJOR_INCIDENT", "INVESTIGATING", "RESOLVED", plain())).isNotNull();
        Facts res = new Facts(null, null, "Failed over to the standby", null, null, null, null, null, null, null, null, null, null, ME);
        assertThat(DeskRecordRules.transitionProblem("MAJOR_INCIDENT", "INVESTIGATING", "RESOLVED", res)).isNull();
        assertThat(DeskRecordRules.transitionProblem("MAJOR_INCIDENT", "RESOLVED", "CLOSED", plain())).contains("review");
        Facts reviewed = new Facts(null, null, "x", "What we learned", null, null, null, null, null, null, null, null, null, ME);
        assertThat(DeskRecordRules.transitionProblem("MAJOR_INCIDENT", "RESOLVED", "CLOSED", reviewed)).isNull();
    }

    @Test
    void aStandardChangeIsApprovedWhenSubmittedButOthersWait() {
        assertThat(DeskRecordRules.statusAfterSubmit("STANDARD")).isEqualTo("APPROVED");
        assertThat(DeskRecordRules.statusAfterSubmit("NORMAL")).isEqualTo("SUBMITTED");
        assertThat(DeskRecordRules.statusAfterSubmit("EMERGENCY")).isEqualTo("SUBMITTED");
        assertThat(DeskRecordRules.needsApproval("STANDARD")).isFalse();
    }

    @Test
    void aChangeCannotBeSubmittedWithoutItsPlanAndWindow() {
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", null, null, "a", "b", "c", BOSS))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", START, END, null, "b", "c", BOSS))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", END, START, "a", "b", "c", BOSS))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", START, END, "a", "b", "c", BOSS))).isNull();
    }

    @Test
    void aHighRiskChangeNeedsATestPlanAndAStandardChangeMustBeLowRisk() {
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "HIGH", START, END, "a", "b", null, BOSS))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("STANDARD", "MEDIUM", START, END, "a", "b", "c", null))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("STANDARD", "LOW", START, END, "a", "b", "c", null))).isNull();
    }

    @Test
    void anApproverIsNeededAndCannotBeWhoRaisedTheChange() {
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", START, END, "a", "b", "c", null))).isNotNull();
        assertThat(DeskRecordRules.submitProblem(change("NORMAL", "LOW", START, END, "a", "b", "c", ME))).isNotNull();
    }

    @Test
    void scheduledNeedsAWindowAndFailedOrCancelledNeedANote() {
        Facts noWindow = change("NORMAL", "LOW", null, null, "a", "b", "c", BOSS);
        assertThat(DeskRecordRules.transitionProblem("CHANGE", "APPROVED", "SCHEDULED", noWindow)).isNotNull();
        assertThat(DeskRecordRules.transitionProblem("CHANGE", "IMPLEMENTING", "FAILED", plain())).isNotNull();
        Facts noted = new Facts(null, null, null, null, "Rolled back", null, null, null, null, null, null, null, null, ME);
        assertThat(DeskRecordRules.transitionProblem("CHANGE", "IMPLEMENTING", "FAILED", noted)).isNull();
    }

    @Test
    void approvalIsNotAManualMove() {
        assertThat(DeskRecordRules.allowedNext("CHANGE", "SUBMITTED")).doesNotContain("APPROVED", "REJECTED");
    }

    @Test
    void windowsOverlapOnlyWhenTheyShareTime() {
        assertThat(DeskRecordRules.overlaps(START, END, START.plusSeconds(1800), END.plusSeconds(1800))).isTrue();
        assertThat(DeskRecordRules.overlaps(START, END, END, END.plusSeconds(60))).isFalse();
    }

    @Test
    void thePlanCanOnlyBeEditedWhileDraftOrSentBack() {
        assertThat(DeskRecordRules.planEditable("DRAFT")).isTrue();
        assertThat(DeskRecordRules.planEditable("REJECTED")).isTrue();
        assertThat(DeskRecordRules.planEditable("APPROVED")).isFalse();
    }

    @Test
    void detailsAreChecked() {
        assertThat(DeskRecordRules.detailsProblem("PROBLEM", " ", null, "NORMAL", null)).isNotNull();
        assertThat(DeskRecordRules.detailsProblem("MAJOR_INCIDENT", "Mail down", null, "HIGH", null)).contains("severity");
        assertThat(DeskRecordRules.detailsProblem("MAJOR_INCIDENT", "Mail down", null, "HIGH", "SEV1")).isNull();
        assertThat(DeskRecordRules.detailsProblem("OTHER", "x", null, "NORMAL", null)).isNotNull();
    }
}
