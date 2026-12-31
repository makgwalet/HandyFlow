package za.co.handyflow.platform.ap.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import za.co.handyflow.platform.ap.application.internal.ApDutyRules.Duty;

/** Finance patch F6: separation of duties in Accounts Payable. */
class ApDutyRulesTest {
    UUID clerk = UUID.randomUUID(), manager = UUID.randomUUID();

    @Test void differentPersonMayAct() { assertNull(ApDutyRules.problem(Duty.APPROVE_OWN_BILL, clerk, manager, 3)); }
    @Test void samePersonRefusedWhenSomeoneElseCan() {
        String p = ApDutyRules.problem(Duty.APPROVE_OWN_BILL, clerk, clerk, 1);
        assertTrue(p.startsWith("You captured this bill"));
        assertTrue(p.contains("one other person can"));
        assertTrue(ApDutyRules.problem(Duty.RELEASE_OWN_BATCH, clerk, clerk, 4).contains("4 other people can"));
    }
    @Test void soleHolderAllowedAndFlagged() {
        assertNull(ApDutyRules.problem(Duty.PAY_OWN_BILL, clerk, clerk, 0));
        assertTrue(ApDutyRules.soleException(clerk, clerk, 0));
        assertFalse(ApDutyRules.soleException(clerk, manager, 0));
        assertFalse(ApDutyRules.soleException(clerk, clerk, 2));
    }
    @Test void unknownEarlierPersonDoesNotBlock() {
        assertNull(ApDutyRules.problem(Duty.SECOND_APPROVAL, null, clerk, 5));
        assertFalse(ApDutyRules.soleException(null, clerk, 0));
    }
    @Test void bankingChangeIgnoresSpacesAndCase() {
        assertFalse(ApDutyRules.bankingChanged("FNB", "Acme", "6200 1234", "250655", "fnb", "ACME", "62001234", "250655"));
        assertTrue(ApDutyRules.bankingChanged("FNB", "Acme", "62001234", "250655", "FNB", "Acme", "62001235", "250655"));
        assertTrue(ApDutyRules.bankingChanged("FNB", "Acme", "62001234", "250655", "FNB", "Acme", "62001234", "198765"));
        assertTrue(ApDutyRules.bankingChanged(null, "Acme", "1", "2", "Nedbank", "Acme", "1", "2"));
    }
    @Test void unverifiedSuppliersNamed() {
        assertNull(ApDutyRules.unverifiedProblem(List.of()));
        assertNull(ApDutyRules.unverifiedProblem(null));
        String p = ApDutyRules.unverifiedProblem(List.of("Sasol", "Acme", "Sasol"));
        assertTrue(p.contains("Acme, Sasol"));
    }

    @Test void whoMayTakeTheNextStep() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        List<UUID> all = List.of(a, b, c);
        assertEquals(new ApDutyRules.Allowed(Set.of(a, b, c), false), ApDutyRules.whoMay(all, List.of()));
        assertEquals(new ApDutyRules.Allowed(Set.of(b, c), false), ApDutyRules.whoMay(all, List.of(a)));
        assertEquals(new ApDutyRules.Allowed(Set.of(c), false), ApDutyRules.whoMay(all, List.of(a, b, a)));
        // nobody is free: the one whose own last step is the longest ago
        assertEquals(new ApDutyRules.Allowed(Set.of(a), true), ApDutyRules.whoMay(all, List.of(a, b, c)));
        assertEquals(new ApDutyRules.Allowed(Set.of(b), true), ApDutyRules.whoMay(all, List.of(a, b, c, a)));
        assertEquals(new ApDutyRules.Allowed(Set.of(a), true), ApDutyRules.whoMay(List.of(a), List.of(a, b, a)));
        assertEquals(new ApDutyRules.Allowed(Set.of(), false), ApDutyRules.whoMay(List.of(), List.of(a)));
    }

    @Test void whoever_did_the_last_step_never_takes_the_next_while_somebody_else_can() {
        var random = new java.util.Random(7);
        List<UUID> people = java.util.stream.Stream.generate(UUID::randomUUID).limit(4).toList();
        for (int i = 0; i < 2000; i++) {
            List<UUID> holders = people.subList(0, 1 + random.nextInt(4));
            List<UUID> earlier = random.ints(1 + random.nextInt(6), 0, 4).mapToObj(people::get).toList();
            var allowed = ApDutyRules.whoMay(holders, earlier);
            assertFalse(allowed.people().isEmpty(), "somebody can always go on");
            if (holders.size() > 1) assertFalse(allowed.people().contains(earlier.get(earlier.size() - 1)));
            assertEquals(allowed.exception(), earlier.containsAll(holders));
        }
    }

    @Test void suppliersWithoutBankDetailsNamed() {
        assertNull(ApDutyRules.missingProblem(List.of()));
        assertTrue(ApDutyRules.missingProblem(List.of("Sasol", "Acme", "Sasol")).startsWith("No bank details for: Acme, Sasol."));
    }
}
