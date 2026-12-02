package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskFollowUpsTest {

    @Test void subjectIsPrefixedOnceAndCut() {
        assertThat(DeskFollowUps.subject("Printer down")).isEqualTo("Follow-up: Printer down");
        assertThat(DeskFollowUps.subject("follow-up: Printer down")).isEqualTo("follow-up: Printer down");
        assertThat(DeskFollowUps.subject("x".repeat(300))).hasSize(200);
        assertThat(DeskFollowUps.subject(null)).isEqualTo("Follow-up:");
    }

    @Test void descriptionPointsBackAndCarriesTheReply() {
        assertThat(DeskFollowUps.description("HD-2026-000001", "CLOSED", "Still broken"))
                .isEqualTo("Follow-up to ticket HD-2026-000001 (CLOSED when the customer replied).\n\nCustomer reply:\nStill broken");
        assertThat(DeskFollowUps.description("A", "B", "y".repeat(20000))).hasSize(10000);
    }
}
