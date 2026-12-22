package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.DeductionRules.Due;
import za.co.handyflow.platform.hr.domain.model.DeductionRules.Take;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Agreed deductions from net pay (audit 3.5): what may be entered and what a pay can bear. */
class DeductionRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 10);
    private static final String CONSENT = "Signed loan agreement of 1 March 2027";

    private static String add(String kind, String desc, String inst, String total, LocalDate start, Integer prio, String consent, boolean self) {
        return DeductionRules.addProblem(kind, desc, inst == null ? null : d(inst), total == null ? null : d(total), start, prio, consent, TODAY, LocalDate.of(2020, 1, 1), self);
    }

    private static Due due(String id, int prio, long created, String inst, String balance) {
        return new Due(new UUID(0, Long.parseLong(id)), "item " + id, prio, Instant.ofEpochSecond(created), d(inst), balance == null ? null : d(balance));
    }

    private static boolean amt(Take t, String v) { return t.amount().compareTo(d(v)) == 0; }

    @Test
    void aGoodLoanIsAccepted() {
        assertThat(add(DeductionRules.LOAN, "Staff loan", "500", "6000", TODAY, 10, CONSENT, false) == null).isTrue();
        assertThat(add(DeductionRules.UNION_DUES, "Union dues", "85.50", null, TODAY, null, CONSENT, false) == null).isTrue();
    }

    @Test
    void aDebtNeedsATotalButDuesDoNot() {
        assertThat(add(DeductionRules.LOAN, "Loan", "500", null, TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.GARNISHEE, "Order", "500", null, TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.STAFF_PURCHASE, "Phone", "500", null, TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.OTHER, "Gym", "500", null, TODAY, null, CONSENT, false) == null).isTrue();
    }

    @Test
    void theConsentOrOrderMustBeNamed() {
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, null, null, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, null, "  ok ", false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, null, "x".repeat(301), false) != null).isTrue();
    }

    @Test
    void amountsDatesAndPrioritiesAreChecked() {
        assertThat(add("RENT", "Loan", "500", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, " ", "500", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "0", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "-5", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500.123", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "7000", "6000", TODAY, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", null, null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY.plusDays(400), null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", LocalDate.of(2019, 1, 1), null, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, 0, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, 1001, CONSENT, false) != null).isTrue();
        assertThat(add(DeductionRules.LOAN, "L".repeat(201), "500", "6000", TODAY, null, CONSENT, false) != null).isTrue();
    }

    @Test
    void nobodyEntersADeductionForThemselves() {
        String p = add(DeductionRules.LOAN, "Loan", "500", "6000", TODAY, null, CONSENT, true);
        assertThat(p != null && p.startsWith("You cannot")).isTrue();
    }

    @Test
    void theBalanceIsTheTotalLessWhatRunsTook() {
        assertThat(DeductionRules.balance(d("6000"), d("1500")).compareTo(d("4500")) == 0).isTrue();
        assertThat(DeductionRules.balance(d("6000"), null).compareTo(d("6000")) == 0).isTrue();
        assertThat(DeductionRules.balance(d("500"), d("600")).signum() == 0).isTrue();
        assertThat(DeductionRules.balance(null, d("600")) == null).isTrue();
    }

    @Test
    void everyoneIsTakenInFullWhenNetPayIsEnough() {
        List<Take> t = DeductionRules.plan(List.of(due("1", 100, 1, "500", "6000"), due("2", 100, 2, "85", null)), d("5000"));
        assertThat(t.size() == 2 && amt(t.get(0), "500") && amt(t.get(1), "85")).isTrue();
        assertThat(t.stream().noneMatch(Take::partial)).isTrue();
    }

    @Test
    void whenNetPayIsShortTheLowestPriorityNumberIsTakenFirstAndTheRestTakesWhatFits() {
        // net 700: order (priority 1) takes 500, loan (priority 5) wants 400 but only 200 is left, dues (priority 9) get nothing
        List<Take> t = DeductionRules.plan(List.of(due("1", 9, 1, "85", null), due("2", 5, 2, "400", "3000"), due("3", 1, 3, "500", "9000")), d("700"));
        assertThat(t.get(0).id().getLeastSignificantBits() == 3 && amt(t.get(0), "500")).isTrue();
        assertThat(t.get(1).id().getLeastSignificantBits() == 2 && amt(t.get(1), "200") && t.get(1).partial()).isTrue();
        assertThat(t.get(2).id().getLeastSignificantBits() == 1 && amt(t.get(2), "0") && t.get(2).partial()).isTrue();
    }

    @Test
    void thePayTakenNeverGoesBelowZero() {
        List<Take> t = DeductionRules.plan(List.of(due("1", 1, 1, "500", null), due("2", 2, 2, "500", null)), d("300"));
        BigDecimal sum = t.stream().map(Take::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum.compareTo(d("300")) == 0).isTrue();
        assertThat(DeductionRules.plan(List.of(due("1", 1, 1, "500", null)), d("-20")).get(0).amount().signum() == 0).isTrue();
        assertThat(DeductionRules.plan(List.of(due("1", 1, 1, "500", null)), null).get(0).amount().signum() == 0).isTrue();
    }

    @Test
    void theLastInstalmentIsWhatIsLeftOwing() {
        List<Take> t = DeductionRules.plan(List.of(due("1", 1, 1, "500", "120")), d("5000"));
        assertThat(amt(t.get(0), "120") && t.get(0).due().compareTo(d("120")) == 0 && !t.get(0).partial()).isTrue();
        assertThat(DeductionRules.plan(List.of(due("1", 1, 1, "500", "0")), d("5000")).isEmpty()).isTrue();
    }

    @Test
    void samePriorityGoesInTheOrderEntered() {
        List<Take> t = DeductionRules.plan(List.of(due("1", 100, 20, "400", null), due("2", 100, 10, "400", null)), d("500"));
        assertThat(t.get(0).id().getLeastSignificantBits() == 2 && amt(t.get(0), "400")).isTrue();
        assertThat(amt(t.get(1), "100")).isTrue();
    }

    @Test
    void statusChangesNeedAReasonAndTheRightStartingPoint() {
        assertThat(DeductionRules.statusChangeProblem("ACTIVE", "PAUSED", "employee on unpaid leave") == null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("PAUSED", "ACTIVE", "back at work") == null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("ACTIVE", "CANCELLED", "loan settled early") == null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("PAUSED", "CANCELLED", "order withdrawn") == null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("CANCELLED", "ACTIVE", "again") != null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("ACTIVE", "ACTIVE", "again please") != null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("PAUSED", "PAUSED", "again please") != null).isTrue();
        assertThat(DeductionRules.statusChangeProblem("ACTIVE", "PAUSED", "no") != null).isTrue();
    }

    @Test
    void anInstalmentChangeIsChecked() {
        assertThat(DeductionRules.instalmentProblem(d("400"), d("6000"), "agreed with employee") == null).isTrue();
        assertThat(DeductionRules.instalmentProblem(d("7000"), d("6000"), "agreed with employee") != null).isTrue();
        assertThat(DeductionRules.instalmentProblem(d("0"), null, "agreed with employee") != null).isTrue();
        assertThat(DeductionRules.instalmentProblem(d("400"), null, "x") != null).isTrue();
    }

    @Test
    void consentFilesFollowTheSameRulesAsOtherRestrictedFiles() {
        byte[] pdf = "%PDF-1.7 ...".getBytes();
        assertThat(DeductionRules.fileProblem("consent.pdf", 1000, pdf, 0) == null).isTrue();
        assertThat(DeductionRules.fileProblem("consent.exe", 1000, pdf, 0) != null).isTrue();
        assertThat(DeductionRules.fileProblem("consent.pdf", 1000, "not a pdf".getBytes(), 0) != null).isTrue();
        assertThat(DeductionRules.fileProblem("consent.pdf", 0, pdf, 0) != null).isTrue();
        assertThat(DeductionRules.fileProblem("consent.pdf", 1000, pdf, DeductionRules.MAX_FILES) != null).isTrue();
        assertThat(DeductionRules.SOURCE.startsWith("restricted-")).isTrue();
    }
}
