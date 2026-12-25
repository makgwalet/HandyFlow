package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Where money handed back comes from (patch 1005): on-account money first, then the newest visit, and the parts add up. */
class RefundSplitRulesTest {

    private static BigDecimal m(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static RefundSplitRules.Held h(UUID c, String when, String held) { return new RefundSplitRules.Held(c, when == null ? null : Instant.parse(when), m(held)); }
    private static String show(List<RefundSplitRules.Part> p) {
        StringBuilder sb = new StringBuilder();
        for (var x : p) sb.append(x.claimId() == null ? "acct" : x.claimId().toString().substring(35)).append('=').append(x.amount().toPlainString()).append(' ');
        return sb.toString().trim();
    }
    private static BigDecimal sum(List<RefundSplitRules.Part> p) { return p.stream().map(RefundSplitRules.Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add); }

    @Test void moneyOnAccountIsTakenFirstAndNoVisitIsTouched() {
        var p = RefundSplitRules.split(m("40.00"), m("50.00"), List.of(h(A, "2026-12-01T08:00:00Z", "100.00")));
        assertThat(show(p)).isEqualTo("acct=40.00");
        assertThat(RefundSplitRules.offVisits(p).signum()).isEqualTo(0);
    }

    @Test void whatIsLeftAfterTheAccountComesOffTheNewestVisitFirst() {
        var p = RefundSplitRules.split(m("130.00"), m("10.00"), List.of(h(A, "2026-11-01T08:00:00Z", "100.00"), h(B, "2026-12-01T08:00:00Z", "80.00")));
        assertThat(show(p)).isEqualTo("acct=10.00 b=80.00 a=40.00");
        assertThat(RefundSplitRules.offVisits(p).toPlainString()).isEqualTo("120.00");
    }

    @Test void aVisitIsNeverTakenBelowNothing() {
        var p = RefundSplitRules.split(m("500.00"), m("0"), List.of(h(A, "2026-11-01T08:00:00Z", "100.00"), h(B, "2026-12-01T08:00:00Z", "80.00")));
        assertThat(sum(p).toPlainString()).isEqualTo("500.00");
        assertThat(show(p)).isEqualTo("acct=320.00 b=80.00 a=100.00"); // the surplus is shown as account money, never lost
    }

    @Test void thePartsAlwaysAddUpToTheRefund() {
        for (String amt : new String[] {"0.01", "10.00", "99.99", "180.00"}) {
            var p = RefundSplitRules.split(m(amt), m("5.00"), List.of(h(A, "2026-11-01T08:00:00Z", "100.00"), h(B, "2026-12-01T08:00:00Z", "80.00")));
            assertThat(sum(p).compareTo(m(amt)) == 0).isTrue();
        }
    }

    @Test void aVisitWithNothingLeftIsSkipped() {
        var p = RefundSplitRules.split(m("30.00"), m("0"), List.of(h(B, "2026-12-01T08:00:00Z", "0"), h(A, "2026-11-01T08:00:00Z", "100.00")));
        assertThat(show(p)).isEqualTo("a=30.00");
    }

    @Test void visitsWithTheSameDateAreTakenInAFixedOrder() {
        var p = RefundSplitRules.split(m("150.00"), m("0"), List.of(h(A, "2026-12-01T08:00:00Z", "100.00"), h(C, "2026-12-01T08:00:00Z", "100.00")));
        assertThat(show(p)).isEqualTo("c=100.00 a=50.00");
    }

    @Test void aVisitWithNoDateIsTreatedAsTheOldest() {
        var p = RefundSplitRules.split(m("150.00"), m("0"), List.of(h(A, null, "100.00"), h(B, "2020-01-01T00:00:00Z", "100.00")));
        assertThat(show(p)).isEqualTo("b=100.00 a=50.00");
    }

    @Test void nothingHeldAndNothingOnAccountShowsAllAsAccountMoney() {
        assertThat(show(RefundSplitRules.split(m("20.00"), m("0"), List.of()))).isEqualTo("acct=20.00");
    }

    @Test void aZeroRefundHasNoParts() {
        assertThat(RefundSplitRules.split(m("0"), m("10"), List.of(h(A, "2026-12-01T08:00:00Z", "5"))).isEmpty()).isTrue();
    }

    @Test void whatIsLeftOnAVisitIsWhatWasLinkedLessWhatRefundsTook() {
        assertThat(RefundSplitRules.remaining(m("100.00"), m("30.00")).toPlainString()).isEqualTo("70.00");
        assertThat(RefundSplitRules.remaining(m("100.00"), null).toPlainString()).isEqualTo("100.00");
        assertThat(RefundSplitRules.remaining(m("10.00"), m("30.00")).signum()).isEqualTo(0);
    }

    @Test void onAccountIsThePaymentLessWhatIsLinkedAndWhatWasAlreadyHandedBackFromIt() {
        assertThat(RefundSplitRules.onAccount(m("200.00"), m("150.00"), m("20.00")).toPlainString()).isEqualTo("30.00");
        assertThat(RefundSplitRules.onAccount(m("200.00"), m("150.00"), null).toPlainString()).isEqualTo("50.00");
        assertThat(RefundSplitRules.onAccount(m("100.00"), m("150.00"), null).signum()).isEqualTo(0);
    }

    @Test void twoRefundsInARowDrawDownTheSameVisitsAndNeverTakeMoreThanWasLinked() {
        var held = new ArrayList<>(List.of(h(A, "2026-11-01T08:00:00Z", "100.00"), h(B, "2026-12-01T08:00:00Z", "80.00")));
        var first = RefundSplitRules.split(m("90.00"), m("0"), held);
        assertThat(show(first)).isEqualTo("b=80.00 a=10.00");
        var held2 = List.of(h(A, "2026-11-01T08:00:00Z", RefundSplitRules.remaining(m("100.00"), m("10.00")).toPlainString()),
                h(B, "2026-12-01T08:00:00Z", RefundSplitRules.remaining(m("80.00"), m("80.00")).toPlainString()));
        var second = RefundSplitRules.split(m("50.00"), m("0"), held2);
        assertThat(show(second)).isEqualTo("a=50.00");
    }

    @Test void theTotalOfThePartsIsWhatTheRefundCountsFor() {
        var p = RefundSplitRules.split(m("130.00"), m("20.00"), List.of(h(A, "2026-11-01T08:00:00Z", "100.00"), h(B, "2026-12-01T08:00:00Z", "80.00")));
        assertThat(RefundSplitRules.total(p).toPlainString()).isEqualTo("130.00");
        assertThat(RefundSplitRules.total(List.of()).signum()).isEqualTo(0);
    }

    // ---- source scans: the wiring that cannot run here ----

    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/clinic/application/internal/" + rel)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
    }

    @Test void theRefundWritesItsPartsInTheSameStepAsTheRefund() throws Exception {
        String s = read("ClinicPatientRefundService.java");
        int refundRow = s.indexOf("INSERT INTO clinic_patient_refunds");
        int parts = s.indexOf("INSERT INTO clinic_patient_refund_parts");
        int audit = s.indexOf("audit(t, by, id,");
        assertThat(refundRow > 0 && parts > refundRow && audit > parts).isTrue();
        assertThat(s.contains("INSERT INTO clinic_patient_refund_parts (id, tenant_id, refund_id, payment_id, patient_id, claim_id, amount) VALUES (?,?,?,?,?,?,?)")).isTrue();
        assertThat(s.contains("UUID.randomUUID(), t, id, paymentId, patientId, part.claimId(), part.amount());")).isTrue();
        assertThat(s.contains("splitParts(t, patientId, paymentId,")).isTrue();
        assertThat(s.contains("FROM clinic_patients WHERE tenant_id = ? AND id = ? FOR UPDATE")).isTrue(); // linking and refunding cannot cross
        assertThat(s.contains("@Transactional\n    public Refund refund(")).isTrue();
    }

    @Test void theRefundListSaysWhichRefundsCountAndTheNewRefundCountsInFull() throws Exception {
        String s = read("ClinicPatientRefundService.java");
        assertThat(s.contains("COALESCE((SELECT SUM(p.amount) FROM clinic_patient_refund_parts p WHERE p.tenant_id = r.tenant_id AND p.refund_id = r.id), 0)")).isTrue();
        assertThat(s.contains("rs.getTimestamp(7).toInstant(), rs.getBigDecimal(8))")).isTrue();
        assertThat(s.contains("Instant.now(), RefundSplitRules.total(parts));")).isTrue();
        assertThat(s.contains("refundedBy, refundedAt, BigDecimal.ZERO);")).isTrue(); // an older record counts for nothing
    }

    @Test void linkingSeesMoneyAlreadyHandedBackFromAccountAndVisitsGetTheirMoneyBack() throws Exception {
        String s = read("ClinicPatientReceivableService.java");
        assertThat(s.contains("+ COALESCE((SELECT SUM(x.amount) FROM clinic_patient_refund_parts x WHERE x.tenant_id = c.tenant_id AND x.claim_id = c.id), 0)")).isTrue();
        assertThat(s.contains("FROM clinic_patient_refund_parts WHERE tenant_id = ? AND payment_id = ? AND claim_id IS NULL")).isTrue();
        assertThat(s.contains("rs.getBigDecimal(2).negate(), BigDecimal::add")).isTrue();
    }

    @Test void theAccountOutstandingListAndStatementAllTakeOffWhatWasHandedBack() throws Exception {
        assertThat(read("ClinicAccountService.java").contains("refunds.countedTotalForPatient(t.getValue(), patientId)")).isTrue();
        String b = read("ClinicBillingService.java");
        assertThat(b.contains("refunds.countedByPatient(tenantId.getValue())")).isTrue();
        assertThat(b.contains(".subtract(handedBack.getOrDefault(patientId, BigDecimal.ZERO)).max(BigDecimal.ZERO)")).isTrue();
        String st = read("ClinicStatementOfAccountService.java");
        assertThat(st.contains("StatementRefundRules.countedInPeriod(refunds.countedForPatient(tenantId.getValue(), patientId), from, to)")).isTrue();
        assertThat(st.contains("StatementRefundRules.balance(CreditNoteRules.net(totalPatientPortion, credited), totalPaid, handedBack)")).isTrue();
        String pdf = read("ClinicStatementOfAccountPdfService.java");
        assertThat(pdf.contains("\"Less money handed back\"")).isTrue();
        assertThat(pdf.contains("StatementRefundRules.note(StatementRefundRules.total(lines), counted)")).isTrue();
    }

    @Test void thePartsTableIsAppendOnlyAndRefundsBeforeItAreNotCounted() throws Exception {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1501__clinic_refund_parts.sql"));
        assertThat(s.contains("BEFORE UPDATE OR DELETE ON clinic_patient_refund_parts")).isTrue();
        assertThat(s.contains("CHECK (amount > 0)")).isTrue();
        assertThat(s.contains("claim_id    UUID          REFERENCES clinic_claims(id),")).isTrue(); // empty means money on account
        assertThat(s.toUpperCase().contains("INSERT INTO CLINIC_PATIENT_REFUND_PARTS")).isFalse();  // no back-fill
    }
}
