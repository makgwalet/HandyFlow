package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CrePortalRulesTest {

    @Test @DisplayName("A link lasts 30 days unless 1 to 365 is asked for")
    void days() {
        assertThat(CrePortalRules.days(null)).isEqualTo(30);
        assertThat(CrePortalRules.days(1)).isEqualTo(1);
        assertThat(CrePortalRules.days(365)).isEqualTo(365);
        assertThat(CrePortalRules.days(0)).isNull();
        assertThat(CrePortalRules.days(366)).isNull();
    }

    @Test @DisplayName("The reference is short and does not show the whole id")
    void reference() {
        String ref = CrePortalRules.reference(UUID.fromString("abcdef12-0000-0000-0000-000000000000"));
        assertThat(ref).isEqualTo("JOB-ABCDEF12");
    }

    @Test @DisplayName("Only a proof waiting on exactly one person can be decided from the portal")
    void actionable() {
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", List.of(new CrePortalRules.Step("PENDING", "tok")))).isEqualTo("tok");
        assertThat(CrePortalRules.actionableToken("PENDING", List.of(new CrePortalRules.Step("PENDING", "tok")))).isEqualTo("tok");
        // several approvers: each has their own emailed link
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", List.of(new CrePortalRules.Step("PENDING", "a"), new CrePortalRules.Step("PENDING", "b")))).isNull();
        // already decided
        assertThat(CrePortalRules.actionableToken("APPROVED", List.of(new CrePortalRules.Step("APPROVED", "tok")))).isNull();
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", List.of(new CrePortalRules.Step("APPROVED", "tok")))).isNull();
        assertThat(CrePortalRules.actionableToken("REJECTED", List.of(new CrePortalRules.Step("PENDING", "tok")))).isNull();
        // no usable token
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", List.of(new CrePortalRules.Step("PENDING", null)))).isNull();
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", List.of())).isNull();
        assertThat(CrePortalRules.actionableToken("IN_PROGRESS", null)).isNull();
    }

    @Test @DisplayName("Staff comments show as the studio, never by a staff member's name")
    void commentAuthor() {
        assertThat(CrePortalRules.commentAuthor("TEAM", "Jane Smith", "Acme Studio")).isEqualTo("Acme Studio");
        assertThat(CrePortalRules.commentAuthor("CLIENT", "Pat", "Acme Studio")).isEqualTo("Pat");
        assertThat(CrePortalRules.commentAuthor("CLIENT", " ", "Acme Studio")).isEqualTo("Client");
        assertThat(CrePortalRules.commentAuthor("CLIENT", null, "Acme Studio")).isEqualTo("Client");
    }
}
