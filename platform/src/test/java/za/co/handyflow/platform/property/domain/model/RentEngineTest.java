package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import za.co.handyflow.platform.property.domain.model.RentEngine.*;

class RentEngineTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void payment_day_29_to_31_is_the_last_day_of_a_short_month() {
        assertEquals(LocalDate.of(2027, 2, 28), RentEngine.dueDate(2027, 2, 31));
        assertEquals(LocalDate.of(2028, 2, 29), RentEngine.dueDate(2028, 2, 30));   // leap year
        assertEquals(LocalDate.of(2026, 12, 31), RentEngine.dueDate(2026, 12, 31));
        assertEquals(LocalDate.of(2026, 12, 1), RentEngine.dueDate(2026, 12, 1));
        assertEquals(LocalDate.of(2026, 4, 30), RentEngine.dueDate(2026, 4, 31));
    }

    @Test
    void pro_rata_counts_the_days_the_lease_covers() {
        assertEquals(d("2741.94"), RentEngine.proRata(d("8500"), 2026, 12, LocalDate.of(2026, 12, 22), null));    // 10 of 31 days
        assertEquals(d("4250.00"), RentEngine.proRata(d("8500"), 2027, 2, LocalDate.of(2027, 2, 15), null));      // 14 of 28 days
        assertEquals(d("8500.00"), RentEngine.proRata(d("8500"), 2026, 12, LocalDate.of(2026, 1, 1), null));      // started earlier: full month
        assertEquals(d("8500.00"), RentEngine.proRata(d("8500"), 2026, 12, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
        assertEquals(d("2741.94"), RentEngine.proRata(d("8500"), 2026, 12, null, LocalDate.of(2026, 12, 10)));    // moved out on the 10th
        assertEquals(d("0.00"), RentEngine.proRata(d("8500"), 2026, 12, LocalDate.of(2027, 1, 5), null));
    }

    @Test
    void a_lease_covers_a_month_only_when_it_runs_in_it() {
        assertTrue(RentEngine.coversMonth(LocalDate.of(2026, 12, 31), null, 2026, 12));
        assertFalse(RentEngine.coversMonth(LocalDate.of(2027, 1, 1), null, 2026, 12));
        assertFalse(RentEngine.coversMonth(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 11, 30), 2026, 12));
        assertTrue(RentEngine.coversMonth(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 1), 2026, 12));
    }

    @Test
    void the_rent_in_force_comes_from_the_latest_term_on_or_before_the_period() {
        List<Term> terms = List.of(new Term(LocalDate.of(2025, 3, 1), d("8500")), new Term(LocalDate.of(2026, 3, 1), d("9222.50")));
        assertEquals(d("8500"), RentEngine.rentFor(terms, LocalDate.of(2026, 2, 1), d("1")));
        assertEquals(d("9222.50"), RentEngine.rentFor(terms, LocalDate.of(2026, 3, 1), d("1")));
        assertEquals(d("1"), RentEngine.rentFor(terms, LocalDate.of(2025, 2, 1), d("1")));
    }

    @Test
    void escalation_is_one_step_per_anniversary_compounding_and_never_repeated() {
        List<Term> opening = List.of(new Term(LocalDate.of(2025, 3, 15), d("8500")));
        List<Escalation> due = RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), d("8.5"), opening, LocalDate.of(2026, 3, 1));
        assertEquals(1, due.size());
        assertEquals(LocalDate.of(2026, 3, 1), due.get(0).effectiveFrom());
        assertEquals(d("9222.50"), due.get(0).newRent());
        // not yet due the month before the anniversary
        assertEquals(0, RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), d("8.5"), opening, LocalDate.of(2026, 2, 28)).size());
        // already applied: nothing more
        List<Term> after = new ArrayList<>(opening);
        after.add(new Term(LocalDate.of(2026, 3, 1), d("9222.50")));
        assertEquals(0, RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), d("8.5"), after, LocalDate.of(2026, 12, 1)).size());
        // a run that has been missed for two years catches up one step per anniversary
        List<Escalation> two = RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), d("8"), opening, LocalDate.of(2027, 6, 1));
        assertEquals(2, two.size());
        assertEquals(d("9180.00"), two.get(0).newRent());
        assertEquals(d("9914.40"), two.get(1).newRent());
        // no rate, no escalation
        assertEquals(0, RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), BigDecimal.ZERO, opening, LocalDate.of(2027, 6, 1)).size());
    }

    @Test
    void a_manual_rent_change_blocks_an_escalation_for_the_same_or_earlier_month() {
        List<Term> terms = List.of(new Term(LocalDate.of(2025, 3, 1), d("8500")), new Term(LocalDate.of(2026, 3, 1), d("9000")));
        assertEquals(0, RentEngine.escalationsDue(LocalDate.of(2025, 3, 15), d("8"), terms, LocalDate.of(2026, 6, 1)).size());
    }

    @Test
    void vat_is_added_only_for_standard_rated_charges() {
        assertEquals(d("150.00"), RentEngine.vat(d("1000.00"), d("15"), true));
        assertEquals(d("50.00"), RentEngine.vat(d("333.33"), d("15"), true));
        assertEquals(d("0.00"), RentEngine.vat(d("1000.00"), d("15"), false));
    }

    @Test
    void a_receipt_pays_the_oldest_charge_first_and_deposit_before_rent_on_the_same_day() {
        UUID old = UUID.randomUUID(), dep = UUID.randomUUID(), rent = UUID.randomUUID(), next = UUID.randomUUID();
        List<Open> open = List.of(
                new Open(next, LocalDate.of(2027, 1, 1), "RENT", d("8500")),
                new Open(rent, LocalDate.of(2026, 12, 1), "RENT", d("8500")),
                new Open(dep, LocalDate.of(2026, 12, 1), "DEPOSIT", d("8500")),
                new Open(old, LocalDate.of(2026, 11, 1), "RENT", d("500")));
        Allocation a = RentEngine.allocate(open, d("9000"), null);
        assertEquals(2, a.parts().size());
        assertEquals(old, a.parts().get(0).chargeId());
        assertEquals(d("500.00"), a.parts().get(0).amount());
        assertEquals(dep, a.parts().get(1).chargeId());
        assertEquals(d("8500.00"), a.parts().get(1).amount());
        assertEquals(d("0.00"), a.credit());
    }

    @Test
    void a_named_charge_is_paid_first_and_an_excess_becomes_credit() {
        UUID a1 = UUID.randomUUID(), a2 = UUID.randomUUID();
        List<Open> open = List.of(new Open(a1, LocalDate.of(2026, 11, 1), "RENT", d("100")), new Open(a2, LocalDate.of(2026, 12, 1), "RENT", d("200")));
        Allocation x = RentEngine.allocate(open, d("250"), a2);
        assertEquals(a2, x.parts().get(0).chargeId());
        assertEquals(d("200.00"), x.parts().get(0).amount());
        assertEquals(a1, x.parts().get(1).chargeId());
        assertEquals(d("50.00"), x.parts().get(1).amount());
        Allocation y = RentEngine.allocate(open, d("1000"), null);
        assertEquals(d("700.00"), y.credit());
        assertEquals(d("1000.00"), RentEngine.allocate(List.of(), d("1000"), null).credit());
    }

    @Test
    void only_charges_past_due_plus_grace_are_arrears() {
        LocalDate due = LocalDate.of(2026, 12, 1);
        assertFalse(RentEngine.overdue(due, 0, LocalDate.of(2026, 12, 1)));
        assertTrue(RentEngine.overdue(due, 0, LocalDate.of(2026, 12, 2)));
        assertFalse(RentEngine.overdue(due, 5, LocalDate.of(2026, 12, 6)));
        assertTrue(RentEngine.overdue(due, 5, LocalDate.of(2026, 12, 7)));
        assertFalse(RentEngine.overdue(LocalDate.of(2027, 1, 1), 0, LocalDate.of(2026, 12, 19)));   // not yet due: current
        assertEquals(1L, RentEngine.daysOverdue(due, 5, LocalDate.of(2026, 12, 7)));
    }

    @Test
    void ageing_buckets() {
        LocalDate t = LocalDate.of(2026, 12, 19);
        assertEquals("CURRENT", RentEngine.bucket(LocalDate.of(2026, 12, 19), t));
        assertEquals("CURRENT", RentEngine.bucket(LocalDate.of(2027, 1, 1), t));
        assertEquals("D1_30", RentEngine.bucket(LocalDate.of(2026, 12, 18), t));
        assertEquals("D31_60", RentEngine.bucket(LocalDate.of(2026, 10, 25), t));
        assertEquals("D61_90", RentEngine.bucket(LocalDate.of(2026, 9, 25), t));
        assertEquals("D90_PLUS", RentEngine.bucket(LocalDate.of(2026, 1, 1), t));
    }
}
