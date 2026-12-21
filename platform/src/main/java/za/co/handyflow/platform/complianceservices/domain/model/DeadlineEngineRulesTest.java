package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** South African business days, the VAT categories, provisional tax, the CIPC annual return and registration expiries. Dates checked against the 2026/2027 calendar. */
class DeadlineEngineRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 24);
    private static final LocalDate END = TODAY.plusMonths(12);
    private static final DueDateRules.Inputs NONE = new DueDateRules.Inputs(null, null);
    private static final Set<LocalDate> HOLIDAYS_2027 = Set.of(d(2027, 1, 1), d(2027, 3, 22), d(2027, 3, 26), d(2027, 3, 29), d(2027, 4, 27), d(2027, 6, 16), d(2027, 8, 9), d(2027, 9, 24));

    private static LocalDate d(int y, int m, int day) { return LocalDate.of(y, m, day); }

    private static List<LocalDate> run(String type, Integer month, Integer day, Integer offDays, DueDateRules.Inputs in, Set<LocalDate> holidays) {
        return DueDateRules.between(new DueDateRules.Rule(type, month, day, offDays, null), in, TODAY, END, holidays::contains).dates();
    }

    @Test @DisplayName("business days: weekends and holidays are not business days; a date moves back to the one before")
    void businessDays() {
        assertThat(BusinessDays.onOrBefore(d(2027, 2, 7), x -> false)).isEqualTo(d(2027, 2, 5));          // a Sunday
        assertThat(BusinessDays.onOrBefore(d(2027, 3, 29), HOLIDAYS_2027::contains)).isEqualTo(d(2027, 3, 25)); // Family Day, Good Friday and the weekend before it
        assertThat(BusinessDays.onOrAfter(d(2027, 3, 26), HOLIDAYS_2027::contains)).isEqualTo(d(2027, 3, 30));
        assertThat(BusinessDays.lastOfMonth(YearMonth.of(2027, 10), x -> false)).isEqualTo(d(2027, 10, 29));
        assertThat(BusinessDays.plus(d(2027, 3, 10), 30, x -> false)).isEqualTo(d(2027, 4, 21));
        assertThat(BusinessDays.plus(d(2027, 3, 10), 30, HOLIDAYS_2027::contains)).isEqualTo(d(2027, 4, 26));
        assertThat(BusinessDays.plus(d(2027, 3, 10), 0, x -> false)).isEqualTo(d(2027, 3, 10));
    }

    @Test @DisplayName("EMP201: the 7th, moved back to a business day (7 Feb 2027 is a Sunday)")
    void emp201() {
        var dates = run("MONTHLY_DAY_BD", null, 7, null, NONE, HOLIDAYS_2027);
        assertThat(dates).hasSize(12).contains(d(2027, 2, 5), d(2027, 1, 7), d(2026, 12, 7)).doesNotContain(d(2027, 2, 7));
    }

    @Test @DisplayName("the old monthly rule is unchanged: it does not move for weekends")
    void oldRuleUnchanged() {
        assertThat(run("MONTHLY_DAY", null, 7, null, NONE, HOLIDAYS_2027)).contains(d(2027, 2, 7));
    }

    @Test @DisplayName("VAT category A is due in even months, category B in odd months, every month for monthly vendors")
    void vatCategories() {
        assertThat(run("VAT_CAT_A", null, null, null, NONE, Set.of(d(2027, 4, 30))))
                .containsExactly(d(2026, 12, 31), d(2027, 2, 26), d(2027, 4, 29), d(2027, 6, 30), d(2027, 8, 31), d(2027, 10, 29));
        assertThat(run("VAT_CAT_B", null, null, null, NONE, Set.of()))
                .containsExactly(d(2026, 11, 30), d(2027, 1, 29), d(2027, 3, 31), d(2027, 5, 31), d(2027, 7, 30), d(2027, 9, 30));
        assertThat(run("MONTH_END_BD", null, null, null, NONE, Set.of())).hasSize(12).first().isEqualTo(d(2026, 11, 30));
    }

    @Test @DisplayName("annual fixed date moved back: EMP501 interim 31 Oct 2027 is a Sunday")
    void annualFixedBd() {
        assertThat(run("ANNUAL_FIXED_BD", 10, 31, null, NONE, Set.of())).containsExactly(d(2027, 10, 29));
        assertThat(run("ANNUAL_FIXED_BD", 5, 31, null, NONE, Set.of())).containsExactly(d(2027, 5, 31));
    }

    @Test @DisplayName("provisional tax: six months into the year and its end; needs the year end month")
    void provisionalTax() {
        assertThat(run("HALF_YEAR_AND_FYE", null, null, null, new DueDateRules.Inputs(2, null), Set.of())).containsExactly(d(2027, 2, 26), d(2027, 8, 31));
        var r = DueDateRules.between(new DueDateRules.Rule("HALF_YEAR_AND_FYE", null, null, null, null), NONE, TODAY, END, x -> false);
        assertThat(r.dates()).isEmpty();
        assertThat(r.reason()).contains("financial year end");
    }

    @Test @DisplayName("CIPC annual return: 30 business days after the anniversary, holidays not counted; none before the first anniversary")
    void cipc() {
        var in = new DueDateRules.Inputs(null, d(2020, 3, 10));
        assertThat(run("ANNIVERSARY_BDAYS", null, null, 30, in, HOLIDAYS_2027)).containsExactly(d(2027, 4, 26));
        assertThat(run("ANNIVERSARY_BDAYS", null, null, 30, in, Set.of())).containsExactly(d(2027, 4, 21));
        assertThat(run("ANNIVERSARY_BDAYS", null, null, 30, new DueDateRules.Inputs(null, d(2027, 1, 5)), Set.of())).isEmpty();
        assertThat(DueDateRules.between(new DueDateRules.Rule("ANNIVERSARY_BDAYS", null, null, 30, null), NONE, TODAY, END, x -> false).reason()).contains("registered");
    }

    @Test @DisplayName("the new rule types are accepted and checked when an obligation is written")
    void validation() {
        for (String t : List.of("MONTH_END_BD", "VAT_CAT_A", "VAT_CAT_B", "HALF_YEAR_AND_FYE")) ObligationRules.dueRule(t, null, null, null, null);
        ObligationRules.dueRule("MONTHLY_DAY_BD", null, 7, null, null);
        ObligationRules.dueRule("ANNUAL_FIXED_BD", 5, 31, null, null);
        ObligationRules.dueRule("ANNIVERSARY_BDAYS", null, null, 30, null);
        assertThatThrownBy(() -> ObligationRules.dueRule("MONTHLY_DAY_BD", null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ObligationRules.dueRule("ANNIVERSARY_BDAYS", null, null, 0, null)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("business days");
        assertThatThrownBy(() -> ObligationRules.dueRule("ANNUAL_FIXED_BD", 2, 30, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(ObligationRules.FREQUENCIES).contains("BIMONTHLY");
    }

    // ---- registration expiry ----

    private static final UUID REG = UUID.randomUUID();
    private static final ExpiryDeadlineRules.Reg ACTIVE = new ExpiryDeadlineRules.Reg(REG, "CSD registration", true, d(2027, 3, 31));

    @Test @DisplayName("an expiry makes a renewal deadline 30 days before it, once")
    void expiryCreates() {
        var plan = ExpiryDeadlineRules.plan(List.of(ACTIVE), List.of());
        assertThat(plan.create()).hasSize(1);
        assertThat(plan.create().get(0).due()).isEqualTo(d(2027, 3, 1));
        assertThat(plan.create().get(0).text()).isEqualTo("Renew CSD registration (expires 31 Mar 2027)");
        var again = ExpiryDeadlineRules.plan(List.of(ACTIVE), List.of(new ExpiryDeadlineRules.Have(UUID.randomUUID(), REG, d(2027, 3, 1), "PENDING")));
        assertThat(again.create()).isEmpty();
        assertThat(again.cancel()).isEmpty();
    }

    @Test @DisplayName("a renewal already done for that date is not made again")
    void expiryDone() {
        var plan = ExpiryDeadlineRules.plan(List.of(ACTIVE), List.of(new ExpiryDeadlineRules.Have(UUID.randomUUID(), REG, d(2027, 3, 1), "DONE")));
        assertThat(plan.create()).isEmpty();
    }

    @Test @DisplayName("a changed expiry cancels the open old date and makes the new one; a done one stays")
    void expiryChanged() {
        UUID open = UUID.randomUUID(), missed = UUID.randomUUID(), done = UUID.randomUUID();
        var plan = ExpiryDeadlineRules.plan(List.of(ACTIVE), List.of(
                new ExpiryDeadlineRules.Have(open, REG, d(2026, 12, 1), "PENDING"), new ExpiryDeadlineRules.Have(missed, REG, d(2026, 6, 1), "MISSED"),
                new ExpiryDeadlineRules.Have(done, REG, d(2025, 12, 1), "DONE")));
        assertThat(plan.cancel()).extracting(ExpiryDeadlineRules.Cancel::deadlineId).containsExactlyInAnyOrder(open, missed);
        assertThat(plan.cancel().get(0).reason()).isEqualTo("The expiry date changed");
        assertThat(plan.create()).extracting(ExpiryDeadlineRules.Create::due).containsExactly(d(2027, 3, 1));
    }

    @Test @DisplayName("an inactive registration or one without an expiry cancels what is open and makes nothing")
    void expiryGone() {
        UUID open = UUID.randomUUID();
        var have = List.of(new ExpiryDeadlineRules.Have(open, REG, d(2027, 3, 1), "PENDING"));
        for (var reg : List.of(new ExpiryDeadlineRules.Reg(REG, "CSD", false, d(2027, 3, 31)), new ExpiryDeadlineRules.Reg(REG, "CSD", true, null))) {
            var plan = ExpiryDeadlineRules.plan(List.of(reg), have);
            assertThat(plan.create()).isEmpty();
            assertThat(plan.cancel()).hasSize(1).first().extracting(ExpiryDeadlineRules.Cancel::reason).asString().contains("no longer active");
        }
    }

    // ---- missed ----

    private static ClientComplianceDeadline pending(LocalDate due) {
        return ClientComplianceDeadline.create(za.co.handyflow.platform.shared.TenantId.generate(), UUID.randomUUID(), null, "OBLIGATION", "VAT201", due, null);
    }

    @Test @DisplayName("open for more than a week after the date means missed; a missed one can still be done or cancelled")
    void missed() {
        LocalDate today = d(2026, 12, 21);
        assertThat(pending(today.minusDays(7)).shouldBeMissed(today)).isFalse();
        assertThat(pending(today.minusDays(8)).shouldBeMissed(today)).isTrue();
        assertThat(pending(today.plusDays(1)).shouldBeMissed(today)).isFalse();
        var d = pending(today.minusDays(30));
        d.markMissed();
        assertThat(d.getStatus()).isEqualTo("MISSED");
        assertThat(d.shouldBeMissed(today)).isFalse();
        d.cancel("No longer applies", null);
        assertThat(d.getStatus()).isEqualTo("CANCELLED");
        var e = pending(today.minusDays(30));
        e.markMissed();
        e.markDone(UUID.randomUUID());
        assertThat(e.getStatus()).isEqualTo("DONE");
    }
}
