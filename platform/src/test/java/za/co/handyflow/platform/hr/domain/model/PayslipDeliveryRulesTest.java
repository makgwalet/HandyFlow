package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.PayslipDeliveryRules.Candidate;
import za.co.handyflow.platform.hr.domain.model.PayslipDeliveryRules.Decision;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PayslipDeliveryRulesTest {

    private static Candidate c(String email, LocalDate sent) { return new Candidate(UUID.randomUUID(), UUID.randomUUID(), email, sent); }

    @Test
    void addressesAreCheckedAndMasked() {
        assertThat(PayslipDeliveryRules.validAddress("jo@example.co.za")).isTrue();
        assertThat(PayslipDeliveryRules.validAddress(" jo@example.co.za ")).isTrue();
        assertThat(PayslipDeliveryRules.validAddress("jo@example")).isFalse();
        assertThat(PayslipDeliveryRules.validAddress("jo example@x.co")).isFalse();
        assertThat(PayslipDeliveryRules.validAddress("a@b.co,c@d.co")).isFalse();
        assertThat(PayslipDeliveryRules.validAddress("a@b.co;c@d.co")).isFalse();
        assertThat(PayslipDeliveryRules.validAddress(null)).isFalse();
        assertThat(PayslipDeliveryRules.validAddress("a@" + "b".repeat(260) + ".co")).isFalse();
        assertThat(PayslipDeliveryRules.masked("jo@example.co.za")).isEqualTo("j***@example.co.za");
        assertThat(PayslipDeliveryRules.masked("bad")).isEqualTo("");
    }

    @Test
    void thePlanSkipsWhoCannotBeSentToAndSaysWhy() {
        List<Decision> d = PayslipDeliveryRules.plan(List.of(c("jo@example.co.za", null), c(null, null), c("  ", null), c("nope", null), c("al@example.co.za", LocalDate.of(2026, 11, 30))), false);
        assertThat(d.get(0).send()).isTrue();
        assertThat(d.get(0).to()).isEqualTo("jo@example.co.za");
        assertThat(d.get(1).skipReason()).isEqualTo("No e-mail address on record.");
        assertThat(d.get(2).skipReason()).isEqualTo("No e-mail address on record.");
        assertThat(d.get(3).skipReason()).isEqualTo("The e-mail address on record is not valid.");
        assertThat(d.get(4).skipReason()).isEqualTo("Already sent on 2026-11-30.");
    }

    @Test
    void aResendSendsAgainToThoseAlreadySentButStillNotToBadAddresses() {
        List<Decision> d = PayslipDeliveryRules.plan(List.of(c("al@example.co.za", LocalDate.of(2026, 11, 30)), c("nope", LocalDate.of(2026, 11, 30))), true);
        assertThat(d.get(0).send()).isTrue();
        assertThat(d.get(1).send()).isFalse();
    }

    @Test
    void theMessageCarriesNoFiguresAndEscapesNames() {
        String h = PayslipDeliveryRules.html("Acme <b>&</b> Co", "Jo<script>", "PR-2026-11", LocalDate.of(2026, 11, 30));
        assertThat(h.contains("<script>")).isFalse();
        assertThat(h.contains("&lt;b&gt;")).isFalse();   // the name is made safe before it is escaped, so no markup survives at all
        assertThat(h.contains("PR-2026-11")).isTrue();
        assertThat(h.contains("2026-11-30")).isTrue();
        assertThat(h.contains("R ")).isFalse();
        assertThat(PayslipDeliveryRules.subject("Acme", "PR-1")).isEqualTo("Your payslip PR-1 from Acme");
        assertThat(PayslipDeliveryRules.subject(null, "PR-1")).isEqualTo("Your payslip PR-1");
    }

    @Test
    void fileNamesCannotLeaveTheirFolderOrBreakAHeader() {
        assertThat(PayslipDeliveryRules.packEntry("E001", "Zulu", "PR-1")).isEqualTo("PR-1/E001 Zulu.pdf");
        String bad = PayslipDeliveryRules.packEntry("../E1\r\n", "O'Neil/..\\x", "PR/../1");
        assertThat(bad.contains("..")).isFalse();
        assertThat(bad.contains("\\")).isFalse();
        assertThat(bad.contains("\r") || bad.contains("\n")).isFalse();
        assertThat(bad.indexOf('/') == bad.lastIndexOf('/')).isTrue();   // one folder only
        assertThat(PayslipDeliveryRules.attachmentName("E001", "PR-1")).isEqualTo("Payslip E001 PR-1.pdf");
        assertThat(PayslipDeliveryRules.attachmentName("E\"1", "PR-1").contains("\"")).isFalse();
    }

    @Test
    void aFailureNeverRepeatsTheServersMessage() {
        String d = PayslipDeliveryRules.failureDetail(new IllegalStateException("550 jo@example.co.za rejected: password=hunter2"));
        assertThat(d.contains("jo@")).isFalse();
        assertThat(d.contains("hunter2")).isFalse();
        assertThat(d).isEqualTo("The e-mail could not be sent (IllegalStateException).");
    }

    @Test
    void markupIsEscapedAsASecondLine() {
        assertThat(PayslipDeliveryRules.esc("<a href=\"x\">&</a>")).isEqualTo("&lt;a href=&quot;x&quot;&gt;&amp;&lt;/a&gt;");
    }

    @Test
    void limitsAndReasons() {
        assertThat(PayslipDeliveryRules.BATCH == 100).isTrue();
        assertThat(PayslipDeliveryRules.PACK_LIMIT == 500).isTrue();
        assertThat(PayslipDeliveryRules.reasonProblem("no") != null).isTrue();
        assertThat(PayslipDeliveryRules.reasonProblem("Staff asked") == null).isTrue();
    }
}
