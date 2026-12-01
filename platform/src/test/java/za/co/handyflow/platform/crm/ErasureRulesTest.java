package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.ErasureRules;

class ErasureRulesTest {
    @Test void confirmationIsTheNameIgnoringCaseAndSpaces() {
        assertThat(ErasureRules.confirms("Acme Plumbing", "  acme plumbing ")).isTrue();
        assertThat(ErasureRules.confirms("Acme Plumbing", "Acme")).isFalse();
        assertThat(ErasureRules.confirms("Acme Plumbing", " ")).isFalse();
        assertThat(ErasureRules.confirms("Acme Plumbing", null)).isFalse();
        assertThat(ErasureRules.confirms(null, "x")).isFalse();
    }

    @Test void blockersAreReportedInOrderWithPlainMessages() {
        assertThat(ErasureRules.blocker("Acme", 0, 0, 0)).isNull();
        assertThat(ErasureRules.blocker("Acme", 2, 1, 1)).contains("2 active bookings");
        assertThat(ErasureRules.blocker("Acme", 0, 1, 1)).contains("1 branch ");
        assertThat(ErasureRules.blocker("Acme", 0, 0, 3)).contains("3 unpaid invoices").contains("'Acme'");
        assertThat(ErasureRules.blocker("Acme", 0, 0, 1)).contains("1 unpaid invoice ");
    }
}
