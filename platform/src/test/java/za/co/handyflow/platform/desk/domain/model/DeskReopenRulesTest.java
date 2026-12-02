package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.desk.domain.model.DeskReopenRules.Action;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DeskReopenRulesTest {

    Instant now = Instant.parse("2026-12-10T10:00:00Z");

    @Test void liveTicketsJustTakeTheReply() {
        for (String s : new String[]{"OPEN", "IN_PROGRESS", "WAITING_ON_THIRD_PARTY"}) {
            assertThat(DeskReopenRules.onCustomerReply(s, null, now, 7)).as(s).isEqualTo(Action.NONE);
        }
        assertThat(DeskReopenRules.onCustomerReply(null, null, now, 7)).isEqualTo(Action.NONE);
    }

    @Test void waitingOnCustomerResumes() {
        assertThat(DeskReopenRules.onCustomerReply("WAITING_ON_CUSTOMER", null, now, 7)).isEqualTo(Action.RESUME);
    }

    @Test void resolvedInsideTheWindowReopens() {
        assertThat(DeskReopenRules.onCustomerReply("RESOLVED", now.minus(Duration.ofDays(3)), now, 7)).isEqualTo(Action.REOPEN);
        assertThat(DeskReopenRules.onCustomerReply("RESOLVED", now.minus(Duration.ofDays(7)), now, 7)).isEqualTo(Action.REOPEN);
        assertThat(DeskReopenRules.onCustomerReply("RESOLVED", null, now, 7)).isEqualTo(Action.REOPEN);
    }

    @Test void resolvedPastTheWindowStartsAFollowUp() {
        assertThat(DeskReopenRules.onCustomerReply("RESOLVED", now.minus(Duration.ofDays(7)).minusSeconds(1), now, 7)).isEqualTo(Action.FOLLOW_UP);
    }

    @Test void aWindowOfZeroNeverReopens() {
        assertThat(DeskReopenRules.onCustomerReply("RESOLVED", now.minus(Duration.ofDays(1)), now, 0)).isEqualTo(Action.FOLLOW_UP);
    }

    @Test void closedAlwaysStartsAFollowUp() {
        assertThat(DeskReopenRules.onCustomerReply("CLOSED", now.minus(Duration.ofDays(1)), now, 7)).isEqualTo(Action.FOLLOW_UP);
    }

    @Test void windowMustBeZeroToNinety() {
        assertThat(DeskReopenRules.windowProblem(7)).isNull();
        assertThat(DeskReopenRules.windowProblem(null)).isNull();
        assertThat(DeskReopenRules.windowProblem(-1)).isNotNull();
        assertThat(DeskReopenRules.windowProblem(91)).isNotNull();
    }
}
