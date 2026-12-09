package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkRules.Account;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkRules.Item;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkRules.Reason;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyWorkRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    private static Account acc(String name, String status, int placedDaysAgo, Integer lastContactDaysAgo, LocalDate promised, Integer promiseContactDaysAgo,
                               Integer receiptDaysAgo, Integer disputeDaysAgo, String balance) {
        return new Account(UUID.randomUUID(), UUID.randomUUID(), name, "R-" + name, new BigDecimal(balance), status, TODAY.minusDays(placedDaysAgo),
                lastContactDaysAgo == null ? null : TODAY.minusDays(lastContactDaysAgo), promiseContactDaysAgo == null ? null : TODAY.minusDays(promiseContactDaysAgo),
                promised, promised == null ? null : new BigDecimal("500"), receiptDaysAgo == null ? null : TODAY.minusDays(receiptDaysAgo),
                disputeDaysAgo == null ? null : TODAY.minusDays(disputeDaysAgo), null);
    }

    @Test
    void aBrokenPromiseNeedsActionAndShowsHowLate() {
        List<Item> r = CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 30, 10, TODAY.minusDays(3), 10, null, null, "1000")), TODAY, 14);
        assertEquals(1, r.size());
        assertEquals(Reason.PROMISE_BROKEN, r.get(0).reason());
        assertTrue(r.get(0).detail().contains("3 day(s) ago"));
    }

    @Test
    void aPaymentAfterThePromiseClearsIt() {
        List<Item> r = CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 30, 5, TODAY.minusDays(3), 10, 4, null, "1000")), TODAY, 14);
        assertTrue(r.isEmpty());
    }

    @Test
    void aPaymentBeforeThePromiseDoesNot() {
        List<Item> r = CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 30, 10, TODAY.minusDays(3), 10, 20, null, "1000")), TODAY, 14);
        assertEquals(Reason.PROMISE_BROKEN, r.get(0).reason());
    }

    @Test
    void aPromiseDueSoonIsFlaggedButNotOneFurtherAway() {
        assertEquals(Reason.PROMISE_DUE, CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 30, 1, TODAY.plusDays(2), 1, null, null, "10")), TODAY, 14).get(0).reason());
        assertTrue(CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 30, 1, TODAY.plusDays(3), 1, null, null, "10")), TODAY, 14).isEmpty());
    }

    @Test
    void neverContactedNeedsAFewDaysAndStaleNeedsTheConfiguredDays() {
        assertTrue(CollAgencyWorkRules.build(List.of(acc("A", "PLACED", 2, null, null, null, null, null, "10")), TODAY, 14).isEmpty());
        assertEquals(Reason.NEVER_CONTACTED, CollAgencyWorkRules.build(List.of(acc("A", "PLACED", 3, null, null, null, null, null, "10")), TODAY, 14).get(0).reason());
        assertTrue(CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 40, 13, null, null, null, null, "10")), TODAY, 14).isEmpty());
        assertEquals(Reason.NO_RECENT_CONTACT, CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 40, 14, null, null, null, null, "10")), TODAY, 14).get(0).reason());
        assertEquals(Reason.NO_RECENT_CONTACT, CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 40, 7, null, null, null, null, "10")), TODAY, 7).get(0).reason());
    }

    @Test
    void anAccountInDisputeOnlyShowsTheDispute() {
        List<Item> r = CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 40, 30, TODAY.minusDays(3), 30, null, 5, "10")), TODAY, 14);
        assertEquals(1, r.size());
        assertEquals(Reason.DISPUTE_OPEN, r.get(0).reason());
        assertTrue(r.get(0).otherReasons().isEmpty());
    }

    @Test
    void finishedAndZeroBalanceAccountsAreLeftOut() {
        assertTrue(CollAgencyWorkRules.build(List.of(acc("A", "RECOVERED", 40, 30, null, null, null, null, "10"), acc("B", "IN_PROGRESS", 40, 30, null, null, null, null, "0")), TODAY, 14).isEmpty());
    }

    @Test
    void severalReasonsShowTheMostPressingAndListTheRest() {
        List<Item> r = CollAgencyWorkRules.build(List.of(acc("A", "IN_PROGRESS", 60, 30, TODAY.minusDays(1), 30, null, null, "10")), TODAY, 14);
        assertEquals(Reason.PROMISE_BROKEN, r.get(0).reason());
        assertEquals(List.of(Reason.NO_RECENT_CONTACT), r.get(0).otherReasons());
    }

    @Test
    void orderedByReasonThenLargestBalance() {
        List<Item> r = CollAgencyWorkRules.build(List.of(
                acc("Stale small", "IN_PROGRESS", 60, 30, null, null, null, null, "10"),
                acc("Stale big", "IN_PROGRESS", 60, 30, null, null, null, null, "900"),
                acc("Dispute", "IN_PROGRESS", 60, 30, null, null, null, 2, "1")), TODAY, 14);
        assertEquals("Dispute", r.get(0).debtorName());
        assertEquals("Stale big", r.get(1).debtorName());
        assertEquals("Stale small", r.get(2).debtorName());
    }
}
