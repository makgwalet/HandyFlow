package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Patient refunds (patch 1000): the rules, and the wiring of the service, controller and table. */
class PatientRefundRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/clinic/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String refusal(Runnable r) { try { r.run(); return null; } catch (IllegalArgumentException e) { return e.getMessage(); } }

    @Test
    void whatCanStillBeHandedBackIsWhatWasPaidLessWhatWasReturned() {
        assertThat(PatientRefundRules.refundable(d("500.00"), d("120.00")).toPlainString()).isEqualTo("380.00");
        assertThat(PatientRefundRules.refundable(d("500.00"), null).toPlainString()).isEqualTo("500.00");
        assertThat(PatientRefundRules.refundable(d("500.00"), d("500.00")).signum() == 0).isTrue();
        assertThat(PatientRefundRules.refundable(d("100.00"), d("150.00")).signum() == 0).isTrue(); // never negative
        assertThat(PatientRefundRules.refundable(null, null).signum() == 0).isTrue();
    }

    @Test
    void theAmountMustBePositiveInCentsAndWithinWhatIsLeft() {
        assertThat(PatientRefundRules.checkAmount(d("50"), d("380.00")).toPlainString()).isEqualTo("50.00");
        assertThat(PatientRefundRules.checkAmount(d("380.00"), d("380.00")).toPlainString()).isEqualTo("380.00");
        assertThat(PatientRefundRules.checkAmount(d("12.50"), d("380.00")).toPlainString()).isEqualTo("12.50");
        assertThat(PatientRefundRules.checkAmount(d("12.500"), d("380.00")).toPlainString()).isEqualTo("12.50");
        assertThat(refusal(() -> PatientRefundRules.checkAmount(null, d("10")))).isNotNull();
        assertThat(refusal(() -> PatientRefundRules.checkAmount(BigDecimal.ZERO, d("10")))).isNotNull();
        assertThat(refusal(() -> PatientRefundRules.checkAmount(d("-5"), d("10")))).isNotNull();
        assertThat(refusal(() -> PatientRefundRules.checkAmount(d("12.505"), d("380.00")))).isEqualTo("An amount has at most two decimal places.");
        assertThat(refusal(() -> PatientRefundRules.checkAmount(d("380.01"), d("380.00")))).isEqualTo("At most 380.00 can still be handed back from this payment.");
        assertThat(refusal(() -> PatientRefundRules.checkAmount(d("1.00"), BigDecimal.ZERO))).isEqualTo("Everything paid on this payment has already been handed back.");
    }

    @Test
    void theJournalPutsTheReceivableBackAndTakesTheMoneyOutOfTheBank() {
        UUID ar = UUID.randomUUID(), bank = UUID.randomUUID();
        var l = PatientRefundRules.lines(d("50.00"), ar, bank);
        assertThat(l.size() == 2).isTrue();
        assertThat(l.get(0).accountId()).isEqualTo(ar);
        assertThat(l.get(0).debit().toPlainString()).isEqualTo("50.00");
        assertThat(l.get(0).credit()).isNull();
        assertThat(l.get(1).accountId()).isEqualTo(bank);
        assertThat(l.get(1).credit().toPlainString()).isEqualTo("50.00");
        assertThat(l.get(1).debit()).isNull();
    }

    @Test
    void aMissingAccountIsNamedInPlainWords() {
        UUID id = UUID.randomUUID();
        assertThat(PatientRefundRules.blocker(id, id)).isNull();
        assertThat(PatientRefundRules.blocker(null, id).contains("Accounts Receivable")).isTrue();
        assertThat(PatientRefundRules.blocker(id, null).contains("bank account")).isTrue();
    }

    @Test
    void theMemoNamesThePaymentAndNoPerson() {
        UUID p = UUID.fromString("9ecb3dc7-75d4-4e56-b0a2-c95d3c7c584f");
        assertThat(PatientRefundRules.description(p)).isEqualTo("Patient refund on payment " + p);
    }

    @Test
    void theRefundIsRecordedAndLockedBeforeItIsPostedAndPostedAfterItCommits() throws Exception {
        String s = read("application/internal/ClinicPatientRefundService.java");
        String refund = s.substring(s.indexOf("public Refund refund("), s.indexOf("public void postToLedger("));
        assertThat(s.contains("@Transactional\n    public Refund refund(")).isTrue();
        assertThat(refund.contains("FROM clinic_payments WHERE id = ? AND tenant_id = ? FOR UPDATE")).isTrue();
        assertThat(refund.contains("PatientRefundRules.checkAmount(amount, PatientRefundRules.refundable(")).isTrue();
        assertThat(refund.contains("ClaimLedgerRules.reason(rawReason)")).isTrue();
        assertThat(refund.contains("FROM clinic_patient_refunds WHERE tenant_id = ? AND payment_id = ?")).isTrue();
        assertThat(refund.contains("accounting.resolveBankAccountGL(")).isTrue();
        assertThat(refund.contains("audit(")).isTrue();
        assertThat(refund.contains("if (by == null) throw new IllegalStateException(")).isTrue(); // the person who authorises must be known
        assertThat(refund.contains("if (pay.get(0)[0] == null) throw new IllegalArgumentException(")).isTrue(); // only a patient's own payment
        assertThat(refund.contains("postOnce")).isFalse(); // the posting is a second step, after commit
        assertThat(refund.indexOf("INSERT INTO clinic_patient_refunds") > refund.indexOf("checkAmount")).isTrue();
    }

    @Test
    void aFailedPostingIsQueuedUnderOneKeyAndNeverThrows() throws Exception {
        String s = read("application/internal/ClinicPatientRefundService.java");
        String post = s.substring(s.indexOf("public void postToLedger("), s.indexOf("public List<Refund> forPatient("));
        assertThat(post.contains("PostingKeys.of(\"clinic\", \"patient-refund\", refundId)")).isTrue();
        assertThat(post.contains("accounting.postOnceOrRecord(tenant, key,")).isTrue();
        assertThat(post.contains("accounting.recordPostingFailure(tenant, key,")).isTrue();
        assertThat(post.contains("accounting.recordUnexpectedPostingFailure(tenant, key,")).isTrue();
        assertThat(post.contains("catch (Exception e)")).isTrue();
        assertThat(post.contains("throw e")).isFalse();
    }

    @Test
    void everySqlStatementCarriesThePractice() throws Exception {
        String s = read("application/internal/ClinicPatientRefundService.java");
        for (String q : new String[]{"FROM clinic_payments WHERE id = ? AND tenant_id = ?", "FROM clinic_patient_refunds WHERE tenant_id = ? AND payment_id = ?",
                "FROM clinic_patient_refunds WHERE id = ? AND tenant_id = ?", "FROM clinic_patient_refunds WHERE tenant_id = ? AND patient_id = ?"})
            assertThat(s.contains(q)).isTrue();
        assertThat(s.contains("INSERT INTO clinic_patient_refunds (id, tenant_id,")).isTrue();
    }

    @Test
    void theControllerRecordsThenPostsAndUsesThePaymentReversalRight() throws Exception {
        String c = read("api/ClinicBillingController.java");
        int at = c.indexOf("@PostMapping(\"/payments/{paymentId}/refund\")");
        assertThat(at >= 0).isTrue();
        String m = c.substring(at, c.indexOf("@PostMapping(\"/payments\")"));
        assertThat(m.contains("@PreAuthorize(\"hasAuthority('CLINIC_PAYMENT_REVERSE')\")")).isTrue();
        assertThat(m.indexOf("refunds.refund(") > 0 && m.indexOf("refunds.refund(") < m.indexOf("refunds.postToLedger(tenant, saved.id())")).isTrue();
        assertThat(m.contains("TenantContext.getCurrentUserId()")).isTrue();
        int b = c.indexOf("@GetMapping(\"/refund-banks\")");
        assertThat(b >= 0 && c.substring(b, b + 120).contains("CLINIC_PAYMENT_REVERSE")).isTrue(); // the same right as the refund itself
        int g = c.indexOf("@GetMapping(\"/patients/{patientId}/refunds\")");
        assertThat(c.substring(g, g + 120).contains("CLINIC_PAYMENT_READ")).isTrue();
    }

    @Test
    void theTableIsAppendOnlyAndHoldsNoSecrets() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1499__clinic_patient_refunds.sql"));
        assertThat(m.contains("CREATE TABLE IF NOT EXISTS clinic_patient_refunds")).isTrue();
        assertThat(m.contains("CHECK (amount > 0)")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON clinic_patient_refunds")).isTrue();
        assertThat(m.contains("tenant_id        UUID          NOT NULL REFERENCES tenants(id)")).isTrue();
        String lower = m.toLowerCase();
        assertThat(lower.contains("card_number") || lower.contains("cvv") || lower.contains("account_number") || lower.contains("pin ")).isFalse();
    }
}
