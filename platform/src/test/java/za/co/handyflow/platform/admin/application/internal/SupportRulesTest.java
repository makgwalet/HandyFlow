package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SupportRulesTest {

    private static final Set<Hidden> ALL = EnumSet.allOf(Hidden.class);

    private static String code(String method, String path, String module, Set<String> allowed, Set<Hidden> hidden) { return SupportRules.refuse(method, path, Optional.ofNullable(module), allowed, hidden).map(SupportRules.Refusal::code).orElse("OPEN"); }

    @Test @DisplayName("An address that nobody named is closed")
    void closedUnlessNamed() {
        assertEquals("OPEN", code("GET", "/api/v1/crm/customers", "crm", Set.of("crm"), ALL));
        assertEquals("SUPPORT_MODULE_CLOSED", code("GET", "/api/v1/crm/customers", "crm", Set.of("fleet"), ALL));
        assertEquals("SUPPORT_MODULE_CLOSED", code("GET", "/api/v1/something-new", null, Set.of("crm", "core"), ALL));
        assertEquals("SUPPORT_MODULE_CLOSED", code("GET", "/api/v1/identity/users", null, Set.of("crm"), ALL));
        assertEquals("OPEN", code("GET", "/api/v1/identity/users", null, Set.of("core"), ALL));
        assertEquals("OPEN", code("GET", "/api/v1/me/access", null, Set.of("crm"), ALL));
    }

    @Test @DisplayName("Tricks with the address do not open anything")
    void tricks() { for (String p : new String[]{"/api/v1/crm/../hr/pay-runs", "/api/v1/crm//x", "/api/v1/crm;a=b/x", "/api/v1/crm/%2e%2e/hr"}) assertEquals("SUPPORT_MODULE_CLOSED", code("GET", p, "crm", Set.of("crm"), Set.of()), p); }

    @Test @DisplayName("Nothing can be changed, not even in an emergency")
    void readOnly() { for (String m : new String[]{"POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"}) assertEquals("SUPPORT_READ_ONLY", code(m, "/api/v1/crm/customers", "crm", Set.of("crm"), Set.of()), m); }

    @Test @DisplayName("Of HR only what says nothing about pay or health is open")
    void hr() {
        Set<String> hr = Set.of("hr");
        assertEquals("OPEN", code("GET", "/api/v1/hr/employees", "hr", hr, ALL));
        for (String p : new String[]{"/api/v1/hr/pay-runs", "/api/v1/hr/employees/1/payslips", "/api/v1/hr/anything-new", "/api/v1/hr/employees/1/disciplinary"}) assertEquals("SUPPORT_HIDDEN", code("GET", p, "hr", hr, ALL), p);
        assertEquals("OPEN", code("GET", "/api/v1/hr/pay-runs", "hr", hr, Set.of(Hidden.HEALTH)));
        assertEquals("SUPPORT_HIDDEN", code("GET", "/api/v1/hr/employees/1/disciplinary", "hr", hr, Set.of(Hidden.HEALTH)));
    }

    @Test @DisplayName("Five working days skip the weekend and public holidays")
    void workingDays() {
        assertEquals(LocalDate.of(2027, 1, 4), SupportRules.workingDaysAfter(LocalDate.of(2026, 12, 24), 5, Set.of(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 26), LocalDate.of(2027, 1, 1))));
        assertEquals(LocalDate.of(2027, 1, 11), SupportRules.workingDaysAfter(LocalDate.of(2027, 1, 4), 5, Set.of()));
    }
}
