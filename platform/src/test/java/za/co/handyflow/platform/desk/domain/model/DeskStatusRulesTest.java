package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskStatusRulesTest {

    @Test void closedTicketCannotBeResolvedStartedOrWaited() {
        for (String a : new String[]{"START", "WAIT_CUSTOMER", "WAIT_THIRD_PARTY", "RESOLVE", "CLOSE"}) {
            assertThat(DeskStatusRules.allowed("CLOSED", a)).as(a).isFalse();
        }
    }

    @Test void onlyResolvedOrClosedCanBeReopened() {
        assertThat(DeskStatusRules.allowed("RESOLVED", "REOPEN")).isTrue();
        assertThat(DeskStatusRules.allowed("CLOSED", "REOPEN")).isTrue();
        assertThat(DeskStatusRules.allowed("OPEN", "REOPEN")).isFalse();
        assertThat(DeskStatusRules.allowed("IN_PROGRESS", "REOPEN")).isFalse();
    }

    @Test void normalLifecycleIsAllowed() {
        assertThat(DeskStatusRules.allowed("OPEN", "START")).isTrue();
        assertThat(DeskStatusRules.allowed("IN_PROGRESS", "WAIT_CUSTOMER")).isTrue();
        assertThat(DeskStatusRules.allowed("WAITING_ON_CUSTOMER", "START")).isTrue();
        assertThat(DeskStatusRules.allowed("WAITING_ON_THIRD_PARTY", "RESOLVE")).isTrue();
        assertThat(DeskStatusRules.allowed("RESOLVED", "CLOSE")).isTrue();
    }

    @Test void resolvedTicketCannotBeStartedWithoutReopening() {
        assertThat(DeskStatusRules.allowed("RESOLVED", "START")).isFalse();
        assertThat(DeskStatusRules.allowed("RESOLVED", "RESOLVE")).isFalse();
    }

    @Test void unknownActionsAndStatusesAreNeverAllowed() {
        assertThat(DeskStatusRules.isKnownAction("DELETE")).isFalse();
        assertThat(DeskStatusRules.isKnownAction(null)).isFalse();
        assertThat(DeskStatusRules.allowed("OPEN", "DELETE")).isFalse();
        assertThat(DeskStatusRules.allowed(null, "START")).isFalse();
        assertThat(DeskStatusRules.allowed("OPEN", null)).isFalse();
    }

    @Test void closedTicketsAreNotEditableAndRefuseCustomerReplies() {
        assertThat(DeskStatusRules.isEditable("CLOSED")).isFalse();
        assertThat(DeskStatusRules.isEditable("RESOLVED")).isTrue();
        assertThat(DeskStatusRules.acceptsCustomerReply("CLOSED")).isFalse();
        assertThat(DeskStatusRules.acceptsCustomerReply("RESOLVED")).isTrue();
    }
}
