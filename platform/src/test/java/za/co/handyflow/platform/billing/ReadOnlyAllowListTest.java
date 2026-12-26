package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.AccessRules.Action;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** That every line matches a real endpoint is checked in ModuleEntitlementCoverageTest, which knows the endpoints. */
class ReadOnlyAllowListTest {

    private static Action of(String method, String path) { return ReadOnlyAllowList.actionOf(method, "/api/v1/" + path); }

    @Test @DisplayName("Payments, credit notes and safety records are accepted while read-only")
    void allowed() {
        assertEquals(Action.ALLOWED_WRITE, of("POST", "invoicing/invoices/8f1c/payments"));
        assertEquals(Action.ALLOWED_WRITE, of("POST", "invoicing/invoices/8f1c/credit-notes"));
        assertEquals(Action.ALLOWED_WRITE, of("POST", "guard/duress"));
        assertEquals(Action.ALLOWED_WRITE, of("post", "clinic/patients/8f1c/allergies/"));
        assertEquals(Action.ALLOWED_WRITE, of("PUT", "projects/1/safety/incidents/2"));
    }

    @Test @DisplayName("Every other change is not, including ones that look alike")
    void refused() {
        assertEquals(Action.WRITE, of("POST", "invoicing/invoices"));
        assertEquals(Action.WRITE, of("PUT", "invoicing/invoices/8f1c/payments"));
        assertEquals(Action.WRITE, of("DELETE", "security/incidents/1/evidence/2"));
        assertEquals(Action.WRITE, of("POST", "invoicing/invoices/8f1c/payments/x"));
        assertEquals(Action.WRITE, of("POST", "crm/customers/export/csv"));
        assertEquals(Action.WRITE, of("POST", "collections-agency/debtor-accounts/1/payment-plans"));
        assertEquals(Action.WRITE, ReadOnlyAllowList.actionOf("POST", "/x/api/v1/guard/duress"));
        assertEquals(Action.WRITE, ReadOnlyAllowList.actionOf(null, null));
    }

    @Test @DisplayName("Exports are recognised on reads, and only on reads or the three named posts")
    void exports() {
        for (String p : new String[] {"crm/customers/export/csv/all", "catalogue/export", "hr/tax-certificates/export.csv", "invoicing/invoices/1/pdf",
                "clinic/billing/claims/1/patient-invoice-pdf", "crm/customers/1/popia-export", "projects/1/export/snag-list", "invoicing/customers/1/statement"})
            assertEquals(Action.EXPORT, of("GET", p), p);
        assertEquals(Action.EXPORT, of("POST", "bookings/privacy/export"));
        for (String p : new String[] {"crm/customers", "property/popia/export-log", "insurance-brokerage/statements", "audit-practice/engagements/1/statements"})
            assertEquals(Action.READ, of("GET", p), p);
    }

    @Test @DisplayName("No line twice, and none deletes anything")
    void tidy() {
        Set<String> seen = new HashSet<>();
        for (ReadOnlyAllowList.Entry e : ReadOnlyAllowList.entries()) {
            assertTrue(seen.add(e.method() + " " + e.path()), "twice: " + e);
            assertTrue(!e.method().equals("DELETE") && !e.method().equals("GET"), "not a change to add: " + e);
        }
    }
}
