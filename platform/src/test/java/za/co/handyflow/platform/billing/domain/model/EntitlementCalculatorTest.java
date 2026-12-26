package za.co.handyflow.platform.billing.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.Account;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.ModuleRow;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSnapshot.Source;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.EntitlementState.Access;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class EntitlementCalculatorTest {

    private static EntitlementState state(Account a, ModuleRow... rows) { return company(a, rows).state(); }

    private static Access access(EntitlementSnapshot s, String key) { return s.modules().containsKey(key) ? s.modules().get(key).access() : null; }

    @Test @DisplayName("Unpaid: 7 days full, then 30 days read-only, then restricted, to the second")
    void unpaidStages() {
        assertEquals(EntitlementState.PAST_DUE, state(new Account(SubscriptionStatus.PAST_DUE, null, days(-7), null, null)));
        assertEquals(EntitlementState.READ_ONLY, state(new Account(SubscriptionStatus.PAST_DUE, null, days(-7).minusSeconds(1), null, null)));
        assertEquals(EntitlementState.READ_ONLY, state(new Account(SubscriptionStatus.SUSPENDED, null, days(-37), null, null)));
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.SUSPENDED, null, days(-37).minusSeconds(1), null, null)));
        assertEquals(days(17), company(unpaid(20)).stateUntil());
    }

    @Test @DisplayName("Missing or contradictory account data gives less access, never more")
    void missingDataIsRestricted() {
        assertEquals(EntitlementState.RESTRICTED, state(null));
        assertFalse(company(null).accountOpen());
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.PILOT, null, null, null, null)));
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.PAST_DUE, null, null, null, null)));
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.SUSPENDED, null, null, null, null)));
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.CANCELLED, null, null, days(9), null)));
    }

    @Test @DisplayName("A company suspended by staff does not get the read-only month")
    void suspendedByStaff() {
        EntitlementFacts f = new EntitlementFacts(TENANT, "SUSPENDED", 1, unpaid(20), List.of(), null, Map.of());
        assertEquals(EntitlementState.RESTRICTED, EntitlementCalculator.calculate(f, NOW).state());
        // suspended while the 7 days are still running can only be a person's doing
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.SUSPENDED, null, days(-2), null, null)));
    }

    @Test @DisplayName("An unpaid trial: read-only for 30 days from its end, whether or not the nightly job has run")
    void trialEnds() {
        assertEquals(EntitlementState.TRIAL, state(trial(1)));
        assertEquals(EntitlementState.READ_ONLY, state(trial(0)));
        assertEquals(EntitlementState.READ_ONLY, state(new Account(SubscriptionStatus.SUSPENDED, days(-29), null, null, null)));
        assertEquals(EntitlementState.RESTRICTED, state(new Account(SubscriptionStatus.SUSPENDED, days(-30), null, null, null)));
    }

    @Test @DisplayName("Cancelled: full until the paid time ends; with an unpaid invoice read-only starts at once")
    void cancelledAccount() {
        assertEquals(EntitlementState.CANCELLING, state(cancelled(2, 12)));
        assertEquals(EntitlementState.READ_ONLY, state(cancelled(20, -5)));
        assertEquals(EntitlementState.RESTRICTED, state(cancelled(60, -31)));
        assertEquals(EntitlementState.READ_ONLY, state(new Account(SubscriptionStatus.CANCELLED, null, days(-9), days(12), days(-1))));
        // a period end nobody moved on for months does not shorten the read-only time
        assertEquals(EntitlementState.READ_ONLY, state(cancelled(3, -200)));
    }

    @Test @DisplayName("ACTIVE with every paid module cancelled is CANCELLING; one still running keeps it ACTIVE")
    void cancellingByModules() {
        assertEquals(EntitlementState.CANCELLING, state(active(), cancelledModule("fleet", 5), cancelledModule("hr", 9)));
        assertEquals(days(9), company(active(), cancelledModule("fleet", 5), cancelledModule("hr", 9)).stateUntil());
        assertEquals(EntitlementState.ACTIVE, state(active(), cancelledModule("fleet", 5), row("hr", "ACTIVE", 499)));
        assertEquals(EntitlementState.ACTIVE, state(active()));
    }

    @Test @DisplayName("tenant_modules decides: active, on trial or paid time left is full; suspended or never taken is nothing")
    void moduleRows() {
        EntitlementSnapshot s = company(active(), row("fleet", "ACTIVE", 299), onTrial("hr", 3), cancelledModule("fuel", 2), row("pos", "SUSPENDED", 399));
        assertEquals(Access.FULL, access(s, "fleet"));
        assertEquals(Source.TRIAL, s.modules().get("hr").source());
        assertEquals(Access.FULL, access(s, "fuel"));
        assertEquals(days(2), s.modules().get("fuel").until());
        assertNull(access(s, "pos"));
        assertNull(access(s, "clinic"));
    }

    @Test @DisplayName("A module that ended is read-only for 30 days, then export only. One that staff switched off is gone")
    void endedModules() {
        EntitlementSnapshot s = company(active(), onTrial("hr", -3), cancelledModule("fuel", -29), cancelledModule("pos", -30), row("clinic", "CANCELLED", 749),
                new ModuleRow("desk", "TRIAL", null, null, false, BigDecimal.TEN, null, false));
        assertEquals(Access.READ_ONLY, access(s, "hr"));
        assertEquals(Access.READ_ONLY, access(s, "fuel"));
        assertEquals(Access.EXPORT_ONLY, access(s, "pos"));
        assertNull(access(s, "clinic"));
        assertNull(access(s, "desk"));   // a trial with no end date counts as over
    }

    @Test @DisplayName("Free core needs a priced module: a trial counts, R0, legacy and Invoicing itself do not")
    void freeCore() {
        assertEquals(Access.FULL, access(company(active(), row("fleet", "ACTIVE", 299)), "crm"));
        assertEquals(Access.FULL, access(company(active(), onTrial("fleet", 3)), "catalogue"));
        assertEquals(Access.FULL, access(company(trial(5)), "invoicing"));   // included while the company is on trial
        assertNull(access(company(active(), row("accountant", "ACTIVE", 0)), "crm"));
        assertNull(access(company(active(), legacy("bookings")), "crm"));
        assertNull(access(company(active(), row("invoicing", "ACTIVE", 199)), "crm"));
        assertNull(access(company(active(), row("projects", "ACTIVE", 299)), "crm"));
        assertNull(access(company(active()), "crm"));
    }

    @Test @DisplayName("After the last priced module the free core is read-only for 30 days, then export only")
    void freeCoreAfterTheLastModule() {
        assertEquals(Access.READ_ONLY, access(company(active(), cancelledModule("fleet", -10), cancelledModule("hr", -50)), "invoicing"));
        assertEquals(Access.EXPORT_ONLY, access(company(active(), cancelledModule("fleet", -31)), "invoicing"));
    }

    @Test @DisplayName("A legacy row gives the module, marked, and survives a trial that runs out")
    void legacyRows() {
        EntitlementSnapshot s = company(active(), legacy("bookings"),
                new ModuleRow("events", "TRIAL", days(-1), null, true, BigDecimal.valueOf(299), null, false));
        assertEquals(Access.FULL, access(s, "bookings"));
        assertEquals(Source.LEGACY, s.modules().get("bookings").source());
        assertEquals(Access.FULL, access(s, "events"));
    }

    @Test @DisplayName("Tier, limits and version are carried through")
    void tierAndLimits() {
        EntitlementFacts f = new EntitlementFacts(TENANT, "ACTIVE", 42, active(), List.of(new ModuleRow("warehousing", "ACTIVE", null, null, false, BigDecimal.valueOf(699), "GROWTH", false)),
                "STARTER", Map.of("SEATS", new EntitlementSnapshot.Limit(5, false)));
        EntitlementSnapshot s = EntitlementCalculator.calculate(f, NOW);
        assertEquals("GROWTH", s.modules().get("warehousing").tier());
        assertEquals(5, s.limits().get("SEATS").value());
        assertEquals("STARTER", s.usageTier());
        assertEquals(42L, s.version());
        assertTrue(s.accountOpen());
    }
}
