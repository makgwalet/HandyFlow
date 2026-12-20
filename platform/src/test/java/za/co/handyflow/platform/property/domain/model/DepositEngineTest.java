package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DepositEngineTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void interest_accrues_daily_and_compounds_monthly() {
        List<DepositEngine.Flow> flows = List.of(new DepositEngine.Flow(LocalDate.of(2027, 1, 1), d("8500")));
        List<DepositEngine.Rate> rates = List.of(new DepositEngine.Rate(LocalDate.of(2026, 1, 1), d("5")));
        List<DepositEngine.Month> m = DepositEngine.interest(flows, rates, LocalDate.of(2027, 2, 28));
        assertEquals(2, m.size());
        assertEquals(d("36.10"), m.get(0).interest());
        assertEquals(d("8536.10"), m.get(0).closing());
        assertEquals(d("32.74"), m.get(1).interest());          // on 8,536.10, not 8,500
        assertEquals(d("8568.84"), m.get(1).closing());
        assertEquals(d("68.84"), DepositEngine.totalInterest(m));
    }

    @Test
    void a_rate_change_in_the_middle_of_a_month_applies_from_its_date() {
        List<DepositEngine.Flow> flows = List.of(new DepositEngine.Flow(LocalDate.of(2027, 1, 1), d("8500")));
        List<DepositEngine.Rate> rates = List.of(new DepositEngine.Rate(LocalDate.of(2026, 1, 1), d("5")), new DepositEngine.Rate(LocalDate.of(2027, 1, 16), d("6")));
        List<DepositEngine.Month> m = DepositEngine.interest(flows, rates, LocalDate.of(2027, 1, 31));
        assertEquals(d("39.82"), m.get(0).interest());
        assertEquals(d("6"), m.get(0).ratePercent());
    }

    @Test
    void a_part_month_at_the_end_is_included_and_no_rate_means_no_interest() {
        List<DepositEngine.Flow> flows = List.of(new DepositEngine.Flow(LocalDate.of(2027, 1, 1), d("8500")));
        List<DepositEngine.Month> part = DepositEngine.interest(flows, List.of(new DepositEngine.Rate(LocalDate.of(2026, 1, 1), d("5"))), LocalDate.of(2027, 1, 15));
        assertEquals(1, part.size());
        assertEquals(d("17.47"), part.get(0).interest());       // 8,500 x 5% x 15/365
        assertEquals(d("0.00"), DepositEngine.totalInterest(DepositEngine.interest(flows, List.of(), LocalDate.of(2027, 3, 31))));
        assertTrue(DepositEngine.interest(List.of(), List.of(), LocalDate.of(2027, 3, 31)).isEmpty());
    }

    @Test
    void money_taken_out_stops_interest_on_it() {
        List<DepositEngine.Flow> flows = List.of(new DepositEngine.Flow(LocalDate.of(2027, 1, 1), d("8500")), new DepositEngine.Flow(LocalDate.of(2027, 1, 16), d("-4000")));
        List<DepositEngine.Rate> rates = List.of(new DepositEngine.Rate(LocalDate.of(2026, 1, 1), d("5")));
        BigDecimal i = DepositEngine.interest(flows, rates, LocalDate.of(2027, 1, 31)).get(0).interest();
        // 15 days on 8,500 plus 16 days on 4,500 at 5% a year
        assertEquals(d("17.47").add(d("9.86")), i);
    }

    @Test
    void settlement_refunds_the_rest_and_caps_deductions_at_what_is_held() {
        DepositEngine.Settlement s = DepositEngine.settle(d("8500"), d("68.84"), d("1200"));
        assertEquals(d("1200.00"), s.applied());
        assertEquals(d("0.00"), s.shortfall());
        assertEquals(d("7368.84"), s.refund());
        DepositEngine.Settlement over = DepositEngine.settle(d("8500"), d("68.84"), d("9000"));
        assertEquals(d("8568.84"), over.applied());
        assertEquals(d("431.16"), over.shortfall());
        assertEquals(d("0.00"), over.refund());
        assertEquals(d("8568.84"), DepositEngine.settle(d("8500"), d("68.84"), BigDecimal.ZERO).refund());
    }

    @Test
    void refund_deadlines_are_7_14_or_21_days() {
        LocalDate end = LocalDate.of(2027, 1, 31);
        assertEquals(LocalDate.of(2027, 2, 7), DepositEngine.refundDeadline(end, false, null, true));
        assertEquals(LocalDate.of(2027, 2, 24), DepositEngine.refundDeadline(end, true, LocalDate.of(2027, 2, 10), true));
        assertEquals(LocalDate.of(2027, 2, 14), DepositEngine.refundDeadline(end, true, null, true));
        assertEquals(LocalDate.of(2027, 2, 21), DepositEngine.refundDeadline(end, false, null, false));
        assertEquals(LocalDate.of(2027, 2, 21), DepositEngine.refundDeadline(end, true, LocalDate.of(2027, 2, 10), false));
    }
}
