package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommercialRulesTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void interest_is_simple_daily_and_counts_both_end_days() {
        // R10,000 at 10.5% a year for 31 days (1 to 31 Dec): 10000 x 0.105 x 31 / 365 = 89.18
        assertEquals(bd("89.18"), CommercialRules.interest(bd("10000"), bd("10.5"), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
        assertEquals(bd("0.00"), CommercialRules.interest(bd("10000"), bd("10.5"), LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4)));
        assertEquals(bd("0.00"), CommercialRules.interest(bd("0"), bd("10.5"), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
        assertEquals(bd("0.00"), CommercialRules.interest(bd("100"), null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
    }

    @Test void in_duplum_caps_interest_and_fees_at_the_capital() {
        assertEquals(bd("300.00"), CommercialRules.roomUnderDuplum(bd("1000"), bd("700")));
        assertEquals(bd("0.00"), CommercialRules.roomUnderDuplum(bd("1000"), bd("1000")));
        assertEquals(bd("0.00"), CommercialRules.roomUnderDuplum(bd("1000"), bd("1500")));
    }

    @Test void late_charges_are_held_to_the_room_and_interest_comes_first() {
        BigDecimal[] a = CommercialRules.lateCharges(bd("89.18"), bd("50"), true, bd("1000"));
        assertEquals(bd("89.18"), a[0]); assertEquals(bd("50.00"), a[1]);
        BigDecimal[] b = CommercialRules.lateCharges(bd("89.18"), bd("50"), true, bd("100"));
        assertEquals(bd("89.18"), b[0]); assertEquals(bd("10.82"), b[1]);
        BigDecimal[] c = CommercialRules.lateCharges(bd("89.18"), bd("50"), true, bd("40"));
        assertEquals(bd("40.00"), c[0]); assertEquals(bd("0.00"), c[1]);
        BigDecimal[] d = CommercialRules.lateCharges(bd("0"), bd("50"), false, bd("1000"));
        assertEquals(bd("0.00"), d[1]);
        assertEquals(bd("0.00"), CommercialRules.lateCharges(bd("10"), null, true, bd("0"))[0]);
    }

    @Test void operating_cost_true_up_both_ways() {
        // 12.5% of R480,000 = R60,000; estimates billed R54,000 -> tenant owes R6,000
        assertEquals(bd("6000.00"), CommercialRules.opexTrueUp(bd("480000"), bd("12.5"), bd("54000")));
        assertEquals(bd("-1500.00"), CommercialRules.opexTrueUp(bd("480000"), bd("12.5"), bd("61500")));
    }

    @Test void turnover_rent_is_the_excess_over_base_rent() {
        // 6% of R2,000,000 = R120,000; base rent charged R100,000 -> R20,000
        assertEquals(bd("20000.00"), CommercialRules.turnoverTopUp(bd("2000000"), bd("6"), bd("100000")));
        assertEquals(bd("0.00"), CommercialRules.turnoverTopUp(bd("1000000"), bd("6"), bd("100000")));
    }

    @Test void interest_follows_part_payments_day_by_day() {
        BigDecimal rate = new BigDecimal("36.5");
        LocalDate due = LocalDate.of(2026, 12, 1), s = LocalDate.of(2026, 12, 1), e = LocalDate.of(2026, 12, 31);
        assertEquals(new BigDecimal("300.00"), CommercialRules.interestOnCharge(new BigDecimal("10000"), due, 0, List.of(), rate, s, e));
        var part = List.of(new CommercialRules.Pay(LocalDate.of(2026, 12, 11), new BigDecimal("4000")));
        assertEquals(new BigDecimal("216.00"), CommercialRules.interestOnCharge(new BigDecimal("10000"), due, 0, part, rate, s, e));
        var full = List.of(new CommercialRules.Pay(LocalDate.of(2026, 12, 11), new BigDecimal("10000")));
        assertEquals(new BigDecimal("90.00"), CommercialRules.interestOnCharge(new BigDecimal("10000"), due, 0, full, rate, s, e));   // paid late: still owes interest for the late days
        assertEquals(new BigDecimal("0.00"), CommercialRules.interestOnCharge(new BigDecimal("10000"), due, 0, List.of(new CommercialRules.Pay(due, new BigDecimal("10000"))), rate, s, e));
        // days before the month are not charged again
        assertEquals(new BigDecimal("310.00"), CommercialRules.interestOnCharge(new BigDecimal("10000"), LocalDate.of(2026, 11, 1), 0, List.of(), rate, s, e));
    }
}
