package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.billing.domain.model.EntitlementCalculator;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.ModuleRow;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSnapshot.Source;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

/** The 16 scenarios of docs/commercial/04_GAPS_ROADMAP_DECISIONS.md section 6, in the same order and numbers. Both rules are switched on. */
class SixteenScenariosTest {

    @AfterEach void clear() { TenantContext.clear(); }

    private static Verdict can(EntitlementSnapshot s, String module, Action a) { return AccessRules.decide(s, module, a, ALL_ON); }

    private static EntitlementSnapshot at(EntitlementFacts f, Instant when) { return EntitlementCalculator.calculate(f, when); }

    @Test @DisplayName("1. A company on trial has the module it is trying and the free core")
    void s01() {
        EntitlementSnapshot s = company(trial(20), onTrial("fleet", 20));
        assertEquals(EntitlementState.TRIAL, s.state());
        for (String m : new String[] {"fleet", "crm", "invoicing", "catalogue"}) assertEquals(Verdict.ALLOW, can(s, m, Action.WRITE), m);
        assertEquals(Verdict.NOT_ON_PLAN, can(s, "hr", Action.READ));
    }

    @Test @DisplayName("2. A paying company has its modules and the free core, nothing else")
    void s02() {
        EntitlementSnapshot s = company(active(), row("hr", "ACTIVE", 499));
        assertEquals(Verdict.ALLOW, can(s, "hr", Action.WRITE));
        assertEquals(Verdict.ALLOW, can(s, "crm", Action.WRITE));
        assertEquals(Verdict.NOT_ON_PLAN, can(s, "fleet", Action.READ));
    }

    @Test @DisplayName("3. Without a priced module there is no free core; a module at R0 does not earn it")
    void s03() {
        assertEquals(Verdict.NOT_ON_PLAN, can(company(active()), "crm", Action.READ));
        assertEquals(Verdict.NOT_ON_PLAN, can(company(active(), row("accountant", "ACTIVE", 0)), "invoicing", Action.READ));
    }

    @Test @DisplayName("4. A module that came with the old plan stays until someone ends it, and does not earn the free core")
    void s04() {
        EntitlementSnapshot s = company(active(), legacy("bookings"));
        assertEquals(Verdict.ALLOW, can(s, "bookings", Action.WRITE));
        assertEquals(Source.LEGACY, s.modules().get("bookings").source());
        assertEquals(Verdict.NOT_ON_PLAN, can(s, "crm", Action.READ));
        assertEquals(Verdict.NOT_ON_PLAN, can(company(active(), row("bookings", "CANCELLED", 299)), "bookings", Action.READ));
    }

    @Test @DisplayName("5. For 7 days after a failed payment nothing changes")
    void s05() {
        EntitlementSnapshot s = company(unpaid(7), row("fleet", "ACTIVE", 299));
        assertEquals(EntitlementState.PAST_DUE, s.state());
        for (Action a : Action.values()) assertEquals(Verdict.ALLOW, can(s, "fleet", a));
    }

    @Test @DisplayName("6. Then 30 days read-only: view, export, payments, credit notes and safety records only")
    void s06() {
        EntitlementSnapshot s = company(unpaid(8), row("fleet", "ACTIVE", 299));
        assertEquals(Verdict.ALLOW, can(s, "fleet", Action.READ));
        assertEquals(Verdict.READ_ONLY, can(s, "fleet", ReadOnlyAllowList.actionOf("POST", "/api/v1/fleet/vehicles")));
        assertEquals(Verdict.ALLOW, can(s, "fleet", ReadOnlyAllowList.actionOf("POST", "/api/v1/fleet/accidents")));
        assertEquals(Verdict.READ_ONLY, can(s, "invoicing", ReadOnlyAllowList.actionOf("POST", "/api/v1/invoicing/invoices")));
        assertEquals(Verdict.ALLOW, can(s, "invoicing", ReadOnlyAllowList.actionOf("POST", "/api/v1/invoicing/invoices/1/payments")));
        assertEquals(Verdict.ALLOW, can(s, "invoicing", ReadOnlyAllowList.actionOf("POST", "/api/v1/invoicing/invoices/1/credit-notes")));
    }

    @Test @DisplayName("7. Then restricted: only exports. Paying brings everything back")
    void s07() {
        ModuleRow fleet = row("fleet", "ACTIVE", 299);
        EntitlementSnapshot s = company(unpaid(38), fleet);
        assertEquals(Verdict.RESTRICTED, can(s, "fleet", Action.READ));
        assertEquals(Verdict.RESTRICTED, can(s, "projects", Action.READ));
        assertEquals(Verdict.ALLOW, can(s, "crm", ReadOnlyAllowList.actionOf("GET", "/api/v1/crm/customers/export/csv")));
        assertEquals(Verdict.ALLOW, can(company(active(), fleet), "fleet", Action.WRITE));
    }

    @Test @DisplayName("8. Cancelled: everything until the paid time ends, 30 days read-only, then exports. The module is remembered throughout")
    void s08() {
        EntitlementFacts f = facts(cancelled(0, 10), row("fleet", "ACTIVE", 299));
        assertEquals(EntitlementState.CANCELLING, at(f, days(9)).state());
        assertEquals(EntitlementState.READ_ONLY, at(f, days(11)).state());
        assertEquals(EntitlementState.RESTRICTED, at(f, days(41)).state());
        assertEquals(Verdict.ALLOW, can(at(f, days(400)), "fleet", Action.EXPORT));
    }

    /** Every controller is walked in ModuleEntitlementCoverageTest; this is the refusal itself. */
    @Test @DisplayName("9. Calling the API of a module the company does not have is refused")
    void s09() {
        FeatureGuard guard = new FeatureGuard(t -> company(active(), row("hr", "ACTIVE", 499)), ALL_OFF);
        TenantContext.setTenantId(TENANT.toString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> guard.requireModule("fleet"));
        guard.requireModule("hr");
    }

    @Test @DisplayName("10. One company's module never opens it for another")
    void s10() {
        UUID other = UUID.randomUUID();
        Map<UUID, EntitlementSnapshot> all = new HashMap<>();
        all.put(TENANT, company(active(), row("fleet", "ACTIVE", 299)));
        all.put(other, company(active()));
        FeatureGuard guard = new FeatureGuard(t -> all.get(t.getValue()), ALL_ON);
        assertTrue(guard.hasModuleFor(TenantId.of(TENANT), "fleet"));
        assertFalse(guard.hasModuleFor(TenantId.of(other), "fleet"));
        TenantContext.setTenantId(other.toString());
        assertFalse(guard.hasModule("fleet"));
    }

    @Test @DisplayName("11. The monthly limits are those of the company's platform tier; without a tier there are none")
    void s11() {
        EntitlementFacts f = new EntitlementFacts(TENANT, "ACTIVE", 1, active(), List.of(), "STARTER", Map.of("INVOICES_ISSUED", new EntitlementSnapshot.Limit(50, false)));
        assertEquals(50, at(f, NOW).limits().get("INVOICES_ISSUED").value());
        assertTrue(company(active()).limits().isEmpty());
    }

    @Test @DisplayName("12. When the last priced module ends, the free core is read-only for 30 days, then exports only")
    void s12() {
        EntitlementFacts f = facts(active(), cancelledModule("fleet", 5));
        assertEquals(Verdict.ALLOW, can(at(f, days(4)), "crm", Action.WRITE));
        assertEquals(Verdict.READ_ONLY, can(at(f, days(6)), "crm", Action.WRITE));
        assertEquals(Verdict.ALLOW, can(at(f, days(34)), "crm", Action.READ));
        assertEquals(Verdict.NOT_ON_PLAN, can(at(f, days(36)), "crm", Action.READ));
        assertEquals(Verdict.ALLOW, can(at(f, days(36)), "crm", Action.EXPORT));
    }

    @Test @DisplayName("13. A booked tier change keeps the current tier and full access until its date")
    void s13() {
        EntitlementSnapshot s = company(active(), new ModuleRow("warehousing", "ACTIVE", null, null, false, BigDecimal.valueOf(699), "BUSINESS", true));
        assertEquals(EntitlementState.CHANGE_SCHEDULED, s.state());
        assertEquals("BUSINESS", s.modules().get("warehousing").tier());
        assertEquals(Verdict.ALLOW, can(s, "warehousing", Action.WRITE));
    }

    @Test @DisplayName("14. A module counts once however it is held, and its better access wins")
    void s14() {
        EntitlementSnapshot s = company(active(), cancelledModule("fleet", -3), row("FLEET", "ACTIVE", 299));
        assertEquals(1L, s.modules().keySet().stream().filter(k -> k.equalsIgnoreCase("fleet")).count());
        assertEquals(EntitlementState.Access.FULL, s.modules().get("fleet").access());
    }

    /** The cache and the fallback read are in EntitlementServiceTest. */
    @Test @DisplayName("15. If the company's access cannot be read, the request fails; it is not allowed")
    void s15() {
        FeatureGuard guard = new FeatureGuard(t -> { throw new IllegalStateException("database error"); }, ALL_OFF);
        TenantContext.setTenantId(TENANT.toString());
        assertThrows(IllegalStateException.class, () -> guard.requireModule("crm"));
        assertThrows(IllegalStateException.class, () -> guard.hasModule("fleet"));
    }

    /** The interceptor side is in ModuleEntitlementInterceptorTest. */
    @Test @DisplayName("16. With nothing switched on, today's answers stay and the report shows the new ones")
    void s16() {
        FeatureGuard guard = new FeatureGuard(t -> company(active()), ALL_OFF);
        TenantContext.setTenantId(TENANT.toString());
        guard.requireModule("crm");
        guard.requireAccount("crm");
        assertEquals(Verdict.NOT_ON_PLAN, guard.reportVerdict("crm"));
        assertEquals(Verdict.NOT_ON_PLAN, guard.reportVerdict("projects"));
    }
}
