package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosMailRulesTest {
    @Test
    void onlyOneCleanAddressIsAccepted() {
        assertThat(PosMailRules.addressProblem("a@b.co")).isNull();
        assertThat(PosMailRules.addressProblem("a@b.co, c@d.co")).isNotNull();
        assertThat(PosMailRules.addressProblem("Ann <a@b.co>")).isNotNull();
        assertThat(PosMailRules.addressProblem("a@b.co\nBcc: x@y.za")).isNotNull();
        assertThat(PosMailRules.addressProblem(" ")).isNotNull();
        assertThat(PosMailRules.addressProblem(null)).isNotNull();
    }

    @Test
    void theMessageIsShort() {
        assertThat(PosMailRules.messageProblem("x".repeat(1000))).isNull();
        assertThat(PosMailRules.messageProblem("x".repeat(1001))).isNotNull();
    }

    @Test
    void subjectAndFileNameAreSafe() {
        assertThat(PosMailRules.subject("A\nB", "Tax invoice", "POS-1")).isEqualTo("A B: Tax invoice POS-1");
        assertThat(PosMailRules.fileName("Credit note", "REF 9/1")).isEqualTo("credit-note-REF-9-1.pdf");
        assertThat(PosMailRules.fileName("", null)).isEqualTo("document.pdf");
    }

    @Test
    void theBodyEscapesWhatWasTyped() {
        String b = PosMailRules.body("Co <x>", "Tax invoice", "POS-1", "hi <b>");
        assertThat(b).contains("hi &lt;b&gt;").contains("Co &lt;x&gt;").contains("tax invoice POS-1");
    }
}
