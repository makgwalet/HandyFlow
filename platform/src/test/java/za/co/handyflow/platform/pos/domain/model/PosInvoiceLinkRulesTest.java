package za.co.handyflow.platform.pos.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosInvoiceLinkRulesTest {

    @Test void aNormalRunGoesNoneClaimedCreated() {
        assertThat(PosInvoiceLinkRules.canMove(null, "CLAIMED")).isTrue();     // old sale counts as NONE
        assertThat(PosInvoiceLinkRules.canMove("NONE", "CLAIMED")).isTrue();
        assertThat(PosInvoiceLinkRules.canMove("CLAIMED", "CREATED")).isTrue();
    }

    @Test void aFailedAttemptMayBeClaimedAgain() {
        assertThat(PosInvoiceLinkRules.canMove("CLAIMED", "FAILED")).isTrue();
        assertThat(PosInvoiceLinkRules.canMove("FAILED", "CLAIMED")).isTrue();
    }

    @Test void createdAndNotLinkedAreFinal() {
        for (String to : new String[]{"NONE", "CLAIMED", "CREATED", "FAILED", "NOT_LINKED"}) {
            assertThat(PosInvoiceLinkRules.canMove("CREATED", to)).isFalse();
            assertThat(PosInvoiceLinkRules.canMove("NOT_LINKED", to)).isFalse();
        }
    }

    @Test void stepsCannotBeSkippedAndUnknownNamesAreRefused() {
        assertThat(PosInvoiceLinkRules.canMove("NONE", "CREATED")).isFalse();
        assertThat(PosInvoiceLinkRules.canMove("NONE", "FAILED")).isFalse();
        assertThat(PosInvoiceLinkRules.canMove("CLAIMED", "BOGUS")).isFalse();
        assertThat(PosInvoiceLinkRules.canMove("BOGUS", "CLAIMED")).isFalse();
    }
}
