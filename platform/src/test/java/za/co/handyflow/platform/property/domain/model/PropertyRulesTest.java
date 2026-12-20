package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PropertyRulesTest {
    private final LocalDate today = LocalDate.of(2026, 12, 19);

    @Test
    void a_lease_must_end_after_it_starts() {
        assertNull(PropertyRules.leaseDatesProblem(today, null));
        assertNull(PropertyRules.leaseDatesProblem(today, today.plusDays(1)));
        assertNotNull(PropertyRules.leaseDatesProblem(today, today));
        assertNotNull(PropertyRules.leaseDatesProblem(today, today.minusDays(1)));
        assertNotNull(PropertyRules.leaseDatesProblem(null, null));
    }

    @Test
    void a_renewal_must_end_in_the_future_and_after_the_current_end() {
        assertNull(PropertyRules.renewalProblem(today.plusDays(10), today.plusDays(375), today));
        assertNull(PropertyRules.renewalProblem(null, today.plusDays(30), today));           // month to month becomes fixed term
        assertNotNull(PropertyRules.renewalProblem(today.plusDays(10), today.plusDays(10), today));
        assertNotNull(PropertyRules.renewalProblem(today.plusDays(10), today.plusDays(5), today));
        assertNotNull(PropertyRules.renewalProblem(null, today, today));                      // not in the future
        assertNotNull(PropertyRules.renewalProblem(null, today.minusDays(1), today));
        assertNotNull(PropertyRules.renewalProblem(null, null, today));
    }

    @Test
    void a_payment_is_refused_when_paid_waived_too_big_empty_or_dated_ahead() {
        BigDecimal owed = new BigDecimal("8500.00");
        assertNull(PropertyRules.paymentProblem("PENDING", owed, new BigDecimal("8500.00"), today, today));
        assertNull(PropertyRules.paymentProblem("PARTIAL", owed, new BigDecimal("0.01"), today, today));
        assertNull(PropertyRules.paymentProblem("OVERDUE", owed, new BigDecimal("100"), today.minusDays(3), today));
        assertNotNull(PropertyRules.paymentProblem("PAID", BigDecimal.ZERO, new BigDecimal("1"), today, today));
        assertNotNull(PropertyRules.paymentProblem("WAIVED", owed, new BigDecimal("1"), today, today));
        assertNotNull(PropertyRules.paymentProblem("PENDING", owed, new BigDecimal("8500.01"), today, today));
        assertNotNull(PropertyRules.paymentProblem("PENDING", owed, BigDecimal.ZERO, today, today));
        assertNotNull(PropertyRules.paymentProblem("PENDING", owed, new BigDecimal("-5"), today, today));
        assertNotNull(PropertyRules.paymentProblem("PENDING", owed, new BigDecimal("10"), today.plusDays(1), today));
    }

    @Test
    void expiry_buckets_and_the_one_notice_per_bucket_rule() {
        assertNull(PropertyRules.expiryThreshold(91));
        assertEquals(Integer.valueOf(90), PropertyRules.expiryThreshold(90));
        assertEquals(Integer.valueOf(90), PropertyRules.expiryThreshold(61));
        assertEquals(Integer.valueOf(60), PropertyRules.expiryThreshold(60));
        assertEquals(Integer.valueOf(30), PropertyRules.expiryThreshold(30));
        assertEquals(Integer.valueOf(30), PropertyRules.expiryThreshold(0));
        assertTrue(PropertyRules.shouldNotify(null, 90));
        assertTrue(PropertyRules.shouldNotify(90, 60));
        assertFalse(PropertyRules.shouldNotify(60, 60));
        assertFalse(PropertyRules.shouldNotify(30, 60));
    }

    @Test
    void a_renewed_lease_can_be_noticed_again_because_the_last_notice_is_cleared() {
        // After a renewal the last-notice value is null, so the first bucket reached sends again (the audit's P6 bug).
        assertFalse(PropertyRules.shouldNotify(30, 30));
        assertTrue(PropertyRules.shouldNotify(null, 30));
    }

    @Test
    void a_lease_past_its_end_date_is_ended_not_expiring() {
        assertTrue(PropertyRules.endedBefore(today.minusDays(1), today));
        assertFalse(PropertyRules.endedBefore(today, today));
        assertFalse(PropertyRules.endedBefore(null, today));
    }

    @Test
    void the_posting_key_is_the_same_for_a_retry_and_different_for_a_second_part_payment() {
        UUID payment = UUID.randomUUID();
        UUID first = PropertyRules.paymentPostingId(payment, new BigDecimal("4000"));
        assertEquals(first, PropertyRules.paymentPostingId(payment, new BigDecimal("4000.00")));
        Set<UUID> keys = new HashSet<>();
        keys.add(first);
        keys.add(PropertyRules.paymentPostingId(payment, new BigDecimal("8500.00")));
        keys.add(PropertyRules.paymentPostingId(UUID.randomUUID(), new BigDecimal("4000")));
        assertEquals(3, keys.size());
    }

    @Test
    void commercial_property_types_are_found() {
        assertTrue(PropertyRules.isCommercial("COMMERCIAL"));
        assertTrue(PropertyRules.isCommercial(" commercial "));
        assertFalse(PropertyRules.isCommercial("RESIDENTIAL"));
        assertFalse(PropertyRules.isCommercial("MIXED_USE"));
        assertFalse(PropertyRules.isCommercial(null));
    }

    @Test
    void day_of_month_ordinals_are_right() {
        assertEquals("1st", PropertyRules.ordinal(1));
        assertEquals("2nd", PropertyRules.ordinal(2));
        assertEquals("3rd", PropertyRules.ordinal(3));
        assertEquals("4th", PropertyRules.ordinal(4));
        assertEquals("11th", PropertyRules.ordinal(11));
        assertEquals("12th", PropertyRules.ordinal(12));
        assertEquals("13th", PropertyRules.ordinal(13));
        assertEquals("21st", PropertyRules.ordinal(21));
        assertEquals("22nd", PropertyRules.ordinal(22));
        assertEquals("23rd", PropertyRules.ordinal(23));
        assertEquals("31st", PropertyRules.ordinal(31));
    }
}
