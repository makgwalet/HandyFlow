package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeRules.Inv;
import za.co.handyflow.platform.debtcollection.application.internal.IntakeRules.Result;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IntakeRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Inv inv(UUID customer, int daysOverdue, String owed) {
        return new Inv(UUID.randomUUID(), customer, TODAY.minusDays(daysOverdue), new BigDecimal(owed));
    }

    @Test
    void groupsOverdueInvoicesByCustomerAndSortsByAmountOwed() {
        Result r = IntakeRules.suggest(List.of(inv(A, 40, "100"), inv(A, 70, "200"), inv(B, 35, "900")), TODAY, 30, null, Set.of(), Set.of());
        assertEquals(2, r.suggestions().size());
        assertEquals(B, r.suggestions().get(0).customerId());
        assertEquals(new BigDecimal("300"), r.suggestions().get(1).overdueOwed());
        assertEquals(70, r.suggestions().get(1).oldestDaysOverdue());
        assertEquals(2, r.suggestions().get(1).overdueCount());
    }

    @Test
    void invoicesNotYetOldEnoughAreCountedInTheTotalButNotAsOverdue() {
        Result r = IntakeRules.suggest(List.of(inv(A, 40, "100"), inv(A, 5, "50")), TODAY, 30, null, Set.of(), Set.of());
        assertEquals(1, r.suggestions().get(0).overdueCount());
        assertEquals(new BigDecimal("100"), r.suggestions().get(0).overdueOwed());
        assertEquals(new BigDecimal("150"), r.suggestions().get(0).allOutstanding());
    }

    @Test
    void customersWithAnOpenCaseAndInvoicesAlreadyOnACaseAreLeftOut() {
        Inv covered = inv(A, 60, "100");
        Result r = IntakeRules.suggest(List.of(covered, inv(B, 60, "100")), TODAY, 30, null, Set.of(covered.id()), Set.of());
        assertEquals(List.of(B), r.suggestions().stream().map(IntakeRules.Suggestion::customerId).toList());
        Result r2 = IntakeRules.suggest(List.of(inv(A, 60, "100"), inv(B, 60, "100")), TODAY, 30, null, Set.of(), Set.of(A));
        assertEquals(List.of(B), r2.suggestions().stream().map(IntakeRules.Suggestion::customerId).toList());
    }

    @Test
    void minimumBalanceAndMinimumDaysApplyToTheOverdueAmount() {
        List<Inv> list = List.of(inv(A, 40, "99.99"), inv(B, 40, "100"));
        assertEquals(1, IntakeRules.suggest(list, TODAY, 30, new BigDecimal("100"), Set.of(), Set.of()).suggestions().size());
        assertEquals(0, IntakeRules.suggest(list, TODAY, 41, null, Set.of(), Set.of()).suggestions().size());
    }

    @Test
    void anInvoiceDueTodayIsNeverOverdueEvenWithZeroMinimumDays() {
        assertEquals(0, IntakeRules.suggest(List.of(inv(A, 0, "100")), TODAY, 0, null, Set.of(), Set.of()).suggestions().size());
        assertEquals(1, IntakeRules.suggest(List.of(inv(A, 1, "100")), TODAY, 0, null, Set.of(), Set.of()).suggestions().size());
    }

    @Test
    void paidInvoicesWalkInInvoicesAndMissingDueDatesAreCountedNotSuggested() {
        Inv noDue = new Inv(UUID.randomUUID(), A, null, new BigDecimal("100"));
        Inv walk = inv(null, 60, "100");
        Result r = IntakeRules.suggest(List.of(inv(A, 60, "0"), walk, noDue), TODAY, 30, null, Set.of(), Set.of());
        assertTrue(r.suggestions().isEmpty());
        assertEquals(1, r.walkInInvoices());
        assertEquals(1, r.noDueDate());
    }
}
