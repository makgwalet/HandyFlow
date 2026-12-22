package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Recurring taxable earnings (audit 3.5, part 2): what may be entered and when one applies. */
class RecurringEarningRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 10);
    private static final String BASIS = "Employment contract clause 7";

    private static String add(String desc, String amount, LocalDate start, LocalDate end, String basis, boolean self) {
        return RecurringEarningRules.addProblem(desc, amount == null ? null : d(amount), start, end, basis, TODAY, LocalDate.of(2020, 1, 1), self);
    }

    @Test
    void aGoodAllowanceIsAccepted() {
        assertThat(add("Cell phone allowance", "350", LocalDate.of(2027, 4, 1), null, BASIS, false) == null).isTrue();
        assertThat(add("Standby allowance", "1200.50", LocalDate.of(2027, 4, 1), LocalDate.of(2027, 9, 30), BASIS, false) == null).isTrue();
    }

    @Test
    void theGapsAreRefused() {
        LocalDate s = LocalDate.of(2027, 4, 1);
        assertThat(add(" ", "350", s, null, BASIS, false) != null).isTrue();
        assertThat(add("x".repeat(201), "350", s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", null, s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "0", s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "-1", s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350.123", s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "10000001", s, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", null, null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", TODAY.plusDays(400), null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", LocalDate.of(2019, 6, 1), null, BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", s, s.minusDays(1), BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", s, TODAY.plusDays(2000), BASIS, false) != null).isTrue();
        assertThat(add("Phone", "350", s, null, null, false) != null).isTrue();
        assertThat(add("Phone", "350", s, null, " ok ", false) != null).isTrue();
        assertThat(add("Phone", "350", s, null, "x".repeat(301), false) != null).isTrue();
    }

    @Test
    void nobodyEntersOneForThemselves() {
        String p = add("Phone", "350", LocalDate.of(2027, 4, 1), null, BASIS, true);
        assertThat(p != null && p.startsWith("You cannot")).isTrue();
    }

    @Test
    void anAllowanceStartingOnTheFirstOfTheMonthTheEmployeeJoinedIsFine() {
        assertThat(RecurringEarningRules.addProblem("Phone", d("350"), LocalDate.of(2027, 3, 1), null, BASIS, TODAY, LocalDate.of(2027, 3, 15), false) == null).isTrue();
        assertThat(RecurringEarningRules.addProblem("Phone", d("350"), LocalDate.of(2027, 2, 28), null, BASIS, TODAY, LocalDate.of(2027, 3, 15), false) != null).isTrue();
    }

    @Test
    void whichPaysAnAllowanceAppliesTo() {
        LocalDate ps = LocalDate.of(2027, 5, 1), pe = LocalDate.of(2027, 5, 31);
        assertThat(RecurringEarningRules.appliesTo("ACTIVE", LocalDate.of(2027, 5, 1), null, ps, pe)).isTrue();
        assertThat(RecurringEarningRules.appliesTo("ACTIVE", LocalDate.of(2027, 5, 31), null, ps, pe)).isTrue();   // starts on the last day: that pay has it
        assertThat(RecurringEarningRules.appliesTo("ACTIVE", LocalDate.of(2027, 6, 1), null, ps, pe)).isFalse();  // starts after the period
        assertThat(RecurringEarningRules.appliesTo("ACTIVE", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 5, 1), ps, pe)).isTrue();   // ends on the first day: still in this pay
        assertThat(RecurringEarningRules.appliesTo("ACTIVE", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30), ps, pe)).isFalse(); // ended before
        assertThat(RecurringEarningRules.appliesTo("PAUSED", LocalDate.of(2027, 1, 1), null, ps, pe)).isFalse();
        assertThat(RecurringEarningRules.appliesTo("CANCELLED", LocalDate.of(2027, 1, 1), null, ps, pe)).isFalse();
    }

    @Test
    void statusAndAmountChangesNeedAReason() {
        assertThat(RecurringEarningRules.statusChangeProblem("ACTIVE", "PAUSED", "on unpaid leave") == null).isTrue();
        assertThat(RecurringEarningRules.statusChangeProblem("PAUSED", "ACTIVE", "back at work") == null).isTrue();
        assertThat(RecurringEarningRules.statusChangeProblem("PAUSED", "CANCELLED", "no longer applies") == null).isTrue();
        assertThat(RecurringEarningRules.statusChangeProblem("CANCELLED", "ACTIVE", "again please") != null).isTrue();
        assertThat(RecurringEarningRules.statusChangeProblem("ACTIVE", "ACTIVE", "again please") != null).isTrue();
        assertThat(RecurringEarningRules.statusChangeProblem("ACTIVE", "PAUSED", "no") != null).isTrue();
        assertThat(RecurringEarningRules.amountProblem(d("400"), "agreed new amount") == null).isTrue();
        assertThat(RecurringEarningRules.amountProblem(d("0"), "agreed new amount") != null).isTrue();
        assertThat(RecurringEarningRules.amountProblem(d("400.001"), "agreed new amount") != null).isTrue();
        assertThat(RecurringEarningRules.amountProblem(d("400"), "x") != null).isTrue();
    }

    @Test
    void eachRefusalSaysWhy() {
        String r = "a good reason";
        assertThat(String.valueOf(RecurringEarningRules.statusChangeProblem("CANCELLED", "PAUSED", r)).contains("cancelled")).isTrue();
        assertThat(String.valueOf(RecurringEarningRules.statusChangeProblem("ACTIVE", "ACTIVE", r)).contains("already")).isTrue();
        assertThat(String.valueOf(RecurringEarningRules.statusChangeProblem("PAUSED", "CANCELLED", r)).contains("cancelled")).isFalse();
        assertThat(RecurringEarningRules.statusChangeProblem("PAUSED", "CANCELLED", r) == null).isTrue();
        assertThat(String.valueOf(RecurringEarningRules.statusChangeProblem("CANCELLED", "ACTIVE", r)).contains("cancelled")).isTrue();
        assertThat(String.valueOf(RecurringEarningRules.statusChangeProblem("ACTIVE", "CANCELLED", "no")).contains("reason")).isTrue();
    }
}
