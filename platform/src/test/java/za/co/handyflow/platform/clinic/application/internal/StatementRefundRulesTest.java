package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Refunds on the patient statement (patch 1002): listed for information, no reason, totals untouched. */
class StatementRefundRulesTest {

    private static ClinicPatientRefundService.Refund r(String instant, String amount) {
        return new ClinicPatientRefundService.Refund(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), new BigDecimal(amount), "Private reason text", UUID.randomUUID(), instant == null ? null : Instant.parse(instant));
    }
    private static LocalDate d(String s) { return LocalDate.parse(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/clinic/application/internal/" + rel)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }

    @Test
    void onlyRefundsInThePeriodAreListedOldestFirst() {
        var all = List.of(r("2026-10-20T08:00:00Z", "30.00"), r("2026-09-01T08:00:00Z", "10.00"), r("2026-10-05T08:00:00Z", "20.00"), r("2026-12-01T08:00:00Z", "99.00"));
        var in = StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31"));
        assertThat(in.size() == 2).isTrue();
        assertThat(in.get(0).amount().toPlainString()).isEqualTo("20.00");
        assertThat(in.get(1).amount().toPlainString()).isEqualTo("30.00");
    }

    @Test
    void theFirstAndLastDaysOfThePeriodAreIncluded() {
        var all = List.of(r("2026-10-01T09:00:00Z", "1.00"), r("2026-10-31T09:00:00Z", "2.00"), r("2026-11-01T09:00:00Z", "3.00"), r("2026-09-30T09:00:00Z", "4.00"));
        assertThat(StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31")).size() == 2).isTrue();
    }

    @Test
    void theDayIsTheSouthAfricanDay() {
        // 22:30 UTC on 31 Oct is 00:30 on 1 Nov in South Africa
        var all = List.of(r("2026-10-31T22:30:00Z", "5.00"));
        assertThat(StatementRefundRules.inPeriod(all, d("2026-11-01"), d("2026-11-30")).size() == 1).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, d("2026-10-01"), d("2026-10-31")).isEmpty()).isTrue();
    }

    @Test
    void anOpenEndMeansNoLimitOnThatSide() {
        var all = List.of(r("2026-01-01T08:00:00Z", "1.00"), r("2026-12-01T08:00:00Z", "2.00"));
        assertThat(StatementRefundRules.inPeriod(all, null, null).size() == 2).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, d("2026-06-01"), null).size() == 1).isTrue();
        assertThat(StatementRefundRules.inPeriod(all, null, d("2026-06-01")).size() == 1).isTrue();
    }

    @Test
    void nothingGivesAnEmptyListAndATotalOfZero() {
        assertThat(StatementRefundRules.inPeriod(null, null, null).isEmpty()).isTrue();
        assertThat(StatementRefundRules.inPeriod(List.of(), null, null).isEmpty()).isTrue();
        assertThat(StatementRefundRules.total(List.of()).signum() == 0).isTrue();
    }

    @Test
    void aRefundWithNoTimeIsLeftOut() {
        assertThat(StatementRefundRules.inPeriod(List.of(r(null, "5.00"), r("2026-10-05T08:00:00Z", "6.00")), null, null).size() == 1).isTrue();
    }

    @Test
    void theTotalAddsEveryLineExactly() {
        var lines = StatementRefundRules.inPeriod(List.of(r("2026-10-05T08:00:00Z", "0.10"), r("2026-10-06T08:00:00Z", "0.20"), r("2026-10-07T08:00:00Z", "50.50")), null, null);
        assertThat(StatementRefundRules.total(lines).toPlainString()).isEqualTo("50.80");
    }

    @Test
    void aLineHoldsADateAndAnAmountOnly() {
        var lines = StatementRefundRules.inPeriod(List.of(r("2026-10-05T08:00:00Z", "5.00")), null, null);
        assertThat(lines.get(0).toString().contains("Private reason text")).isFalse();
        assertThat(StatementRefundRules.Line.class.getRecordComponents().length == 2).isTrue();
    }

    @Test
    void theStatementListsRefundsAfterThePaymentsAndTakesOffOnlyWhatCounts() throws Exception {
        String s = read("ClinicStatementOfAccountPdfService.java");
        int pay = s.indexOf("addPaymentsTable(document, statement, bold, regular);");
        int back = s.indexOf("addHandedBack(document, StatementRefundRules.inPeriod(refundService.forPatient(tenantId, patientId), from, to), statement.handedBack(), bold, regular);");
        assertThat(pay > 0 && back > pay).isTrue();
        String m = s.substring(s.indexOf("private void addHandedBack("), s.indexOf("private void addTotalRow("));
        assertThat(m.contains("if (lines.isEmpty()) return;")).isTrue();
        assertThat(m.contains("StatementRefundRules.note(StatementRefundRules.total(lines), counted)")).isTrue();
        assertThat(m.contains("reason")).isFalse();
        assertThat(m.contains("totalPaid")).isFalse();
        assertThat(m.contains("balance")).isFalse();
        String totals = s.substring(s.indexOf("addTotalRow(totals, \"Total patient portion\""), s.indexOf("doc.add(totals);"));
        assertThat(totals.contains("s.totalPaid()") && totals.contains("s.balance()")).isTrue();
        assertThat(totals.contains("if (s.handedBack() != null && s.handedBack().signum() > 0) addTotalRow(totals, \"Less money handed back\", \"- \" + zar(s.handedBack()), regular);")).isTrue();
        assertThat(totals.indexOf("Less money handed back") > totals.indexOf("Total paid") && totals.indexOf("Less money handed back") < totals.indexOf("Balance owing")).isTrue();
    }

    private static ClinicPatientRefundService.Counted c(String instant, String amount) { return new ClinicPatientRefundService.Counted(UUID.randomUUID(), Instant.parse(instant), new BigDecimal(amount)); }

    @Test
    void onlyCountedRefundsInThePeriodAreTakenOff() {
        var all = List.of(c("2026-10-20T08:00:00Z", "30.00"), c("2026-09-01T08:00:00Z", "10.00"), c("2026-12-01T08:00:00Z", "99.00"));
        assertThat(StatementRefundRules.countedInPeriod(all, d("2026-10-01"), d("2026-10-31")).toPlainString()).isEqualTo("30.00");
        assertThat(StatementRefundRules.countedInPeriod(all, null, null).toPlainString()).isEqualTo("139.00");
        assertThat(StatementRefundRules.countedInPeriod(null, null, null).signum()).isEqualTo(0);
        assertThat(StatementRefundRules.countedInPeriod(List.of(), d("2026-10-01"), d("2026-10-31")).signum()).isEqualTo(0);
    }

    @Test
    void theSouthAfricanDateDecidesWhichDayACountedRefundFallsOn() {
        var late = List.of(c("2026-10-31T22:30:00Z", "25.00")); // 1 November at 00:30 in South Africa
        assertThat(StatementRefundRules.countedInPeriod(late, d("2026-10-01"), d("2026-10-31")).signum()).isEqualTo(0);
        assertThat(StatementRefundRules.countedInPeriod(late, d("2026-11-01"), d("2026-11-30")).toPlainString()).isEqualTo("25.00");
    }

    @Test
    void theBalanceGoesBackUpByWhatWasHandedBack() {
        assertThat(StatementRefundRules.balance(new BigDecimal("300"), new BigDecimal("300"), new BigDecimal("100")).toPlainString()).isEqualTo("100");
        assertThat(StatementRefundRules.balance(new BigDecimal("300"), new BigDecimal("300"), BigDecimal.ZERO).signum()).isEqualTo(0);
        assertThat(StatementRefundRules.balance(new BigDecimal("300"), new BigDecimal("500"), new BigDecimal("100")).signum()).isEqualTo(0); // still in credit
        assertThat(StatementRefundRules.balance(null, null, null).signum()).isEqualTo(0);
        assertThat(StatementRefundRules.balance(new BigDecimal("300"), new BigDecimal("100"), null).toPlainString()).isEqualTo("200");
    }

    @Test
    void theNoteSaysHowMuchOfTheListWasTakenOff() {
        assertThat(StatementRefundRules.note(new BigDecimal("50"), BigDecimal.ZERO)).isEqualTo("Total handed back: R 50.00. Shown for information; it is not included in the totals above.");
        assertThat(StatementRefundRules.note(new BigDecimal("50"), null)).isEqualTo("Total handed back: R 50.00. Shown for information; it is not included in the totals above.");
        assertThat(StatementRefundRules.note(new BigDecimal("50"), new BigDecimal("50.00"))).isEqualTo("Total handed back: R 50.00. It has been taken off the amount shown as paid.");
        assertThat(StatementRefundRules.note(new BigDecimal("1250"), new BigDecimal("250"))).isEqualTo("Total handed back: R 1,250.00. R 250.00 of it has been taken off the amount shown as paid; the rest was handed back earlier and is shown for information.");
    }
}
