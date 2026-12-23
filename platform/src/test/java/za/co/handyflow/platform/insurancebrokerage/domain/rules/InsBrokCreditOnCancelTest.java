package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokCreditOnCancelTest {
    private static String src(String rel) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel)); }
    private static String body(String s, String sig) { int i = s.indexOf(sig); assertThat(i > 0).isTrue(); return s.substring(i, s.indexOf("\n    }\n", i)); }

    @Test void theSwitchIsOffByDefaultAndOnlyAnAdminCanChangeIt() throws IOException {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1478__insbrok_credit_on_cancel.sql"));
        assertThat(m.contains("credit_on_cancel BOOLEAN NOT NULL DEFAULT FALSE")).isTrue();
        String s = src("application/internal/InsBrokSettingsService.java");
        assertThat(body(s, "public boolean creditOnCancel(").contains("return !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0));")).isTrue();
        String c = src("api/InsBrokSettingsController.java");
        assertThat(c.substring(c.indexOf("@PutMapping"), c.indexOf("public", c.indexOf("@PutMapping"))).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')")).isTrue();
        assertThat(c.contains("req.creditOnCancel()")).isTrue();
        assertThat(s.contains("before.put(\"credit on cancel\"") && s.contains("after.put(\"credit on cancel\", credit)")).isTrue();
        assertThat(s.contains("credit_on_cancel = EXCLUDED.credit_on_cancel")).isTrue();
    }

    @Test void cancellingCreditsOnlyWhenSwitchedOn() throws IOException {
        String cancel = body(src("application/internal/InsBrokPolicyService.java"), "public InsBrokPolicy cancel(");
        assertThat(cancel.contains("int credited = settingsService.creditOnCancel(tenantId) ? commissionInvoiceService.creditOpenBalancesForPolicy(tenantId, saved.getId(), InsBrokAccessService.currentUser()) : 0;")).isTrue();
        assertThat(cancel.indexOf("voidForPolicy") < cancel.indexOf("creditOpenBalancesForPolicy")).isTrue();
        assertThat(cancel.contains("raised)")).isTrue();
    }

    @Test void onlySentInvoicesOfThatPolicyAreCreditedForTheWholeOpenBalanceAndNothingIsPaidBack() throws IOException {
        String b = body(src("application/internal/InsBrokCommissionInvoiceService.java"), "public int creditOpenBalancesForPolicy(");
        assertThat(b.contains("WHERE tenant_id = ? AND policy_id = ? AND status IN ('SENT', 'PARTIAL')")).isTrue();
        assertThat(b.contains("findActive(tenantId, id).balance().setScale(2, java.math.RoundingMode.HALF_UP)")).isTrue();
        assertThat(b.contains("issueCreditNote(tenantId, id, owing, \"Policy cancelled\", issuedBy)")).isTrue();
        assertThat(b.contains("if (owing.signum() <= 0) continue;")).isTrue();
        assertThat(b.contains("DRAFT")).isFalse();
        assertThat(b.contains("amount_paid") || b.contains("recordPayment") || b.contains("clawback")).isFalse();
        assertThat(b.contains("catch")).isFalse();
    }

    @Test void theCreditNoteReasonPassesTheSameRuleAsAManualOne() {
        assertThat(InsBrokCreditNoteRules.reasonProblem("Policy cancelled")).isNull();
    }

    @Test void cancellingNeedsTheSameRightAsAManualCreditNote() throws IOException {
        String p = src("api/InsBrokPolicyController.java");
        int i = p.indexOf("@PostMapping(\"/{id}/cancel\")");
        assertThat(p.substring(i, p.indexOf("public", i)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isTrue();
        String c = src("api/InsBrokCommissionInvoiceController.java");
        int j = c.indexOf("@PostMapping(\"/commission-invoices/{id}/credit-notes\")");
        assertThat(c.substring(j, c.indexOf("public", j)).contains("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")).isTrue();
    }
}
