package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdminPasswordRulesTest {

    @Test void refusesShortRepetitiveOverlongAndNameBasedPasswords() {
        assertThat(AdminPasswordRules.problem(null, "a@b.c")).isNotNull();
        assertThat(AdminPasswordRules.problem("elevenchars", "a@b.c")).contains("12");
        assertThat(AdminPasswordRules.problem("aaaaaaaaaaaaaa", "a@b.c")).contains("repetitive");
        assertThat(AdminPasswordRules.problem("abcdefgh".repeat(10), "a@b.c")).contains("72");
        assertThat(AdminPasswordRules.problem("Thandi-is-the-owner", "thandi@handyflow.co.za")).contains("e-mail name");
    }

    @Test void acceptsAnOrdinaryPassphrase() {
        assertThat(AdminPasswordRules.problem("seven yellow bakkies", "thandi@handyflow.co.za")).isNull();
    }
}
