package za.co.handyflow.platform.billing.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.billing.EntitlementSwitches;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class ModuleEntitlementInterceptorTest {

    @BeforeEach void signIn() { TenantContext.setTenantId(TENANT.toString()); }

    @AfterEach void clear() { TenantContext.clear(); RequestContextHolder.resetRequestAttributes(); }

    private static boolean call(EntitlementSource source, EntitlementSwitches on, String enforce, String method, String path) {
        MockHttpServletRequest r = new MockHttpServletRequest(method, path);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(r));
        FeatureGuard guard = new FeatureGuard(source, on);
        return new ModuleEntitlementInterceptor(new GuardProvider(guard), new EntitlementMode(false, enforce)).preHandle(r, new MockHttpServletResponse(), null);
    }

    @Test @DisplayName("A module that is only reported lets the request through; naming it refuses")
    void reportThenEnforce() {
        EntitlementSnapshot s = company(active());
        assertTrue(call(t -> s, ALL_OFF, "", "GET", "/api/v1/hr/employees"));
        assertThrows(ResponseStatusException.class, () -> call(t -> s, ALL_OFF, "hr", "GET", "/api/v1/hr/employees"));
        assertTrue(call(t -> s, ALL_OFF, "projects", "GET", "/api/v1/projects/1/tasks"));   // no catalogue row: never refused
        assertTrue(call(t -> s, ALL_OFF, "crm", "GET", "/api/v1/crm/customers"));           // the free-core rule is off
        assertThrows(ResponseStatusException.class, () -> call(t -> s, ALL_ON, "crm", "GET", "/api/v1/crm/customers"));
    }

    @Test @DisplayName("Read-only covers modules that are still in report mode, except the allowed changes")
    void readOnlyCoversReportedModules() {
        EntitlementSnapshot s = inState(EntitlementState.READ_ONLY);
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> call(t -> s, ALL_ON, "", "POST", "/api/v1/hr/employees"));
        assertEquals("SUBSCRIPTION_READ_ONLY", e.getErrorCode());
        assertTrue(call(t -> s, ALL_ON, "", "GET", "/api/v1/hr/employees"));
        assertTrue(call(t -> s, ALL_ON, "", "POST", "/api/v1/hr/emp201/1/pay"));
        assertTrue(call(t -> s, ALL_ON, "", "POST", "/api/v1/projects/1/safety/incidents"));
    }

    @Test @DisplayName("Portals, shared services and people without a company are left alone")
    void leftAlone() {
        EntitlementSource broken = t -> { throw new IllegalStateException("must not be asked"); };
        for (String p : new String[] {"/api/v1/property/portal/leases", "/api/v1/billing/subscription", "/api/v1/auth/login", "/api/v1/me/access"})
            assertTrue(call(broken, ALL_ON, "property", "POST", p));
        TenantContext.clear();
        assertTrue(call(broken, ALL_ON, "hr", "POST", "/api/v1/hr/employees"));
    }

    @Test @DisplayName("When access cannot be read: a reported module still works, an enforced one fails")
    void unreadable() {
        EntitlementSource broken = t -> { throw new IllegalStateException("database error"); };
        assertTrue(call(broken, ALL_OFF, "", "GET", "/api/v1/hr/employees"));
        assertThrows(IllegalStateException.class, () -> call(broken, ALL_OFF, "hr", "GET", "/api/v1/hr/employees"));
    }

    private record GuardProvider(FeatureGuard guard) implements org.springframework.beans.factory.ObjectProvider<FeatureGuard> {
        @Override public FeatureGuard getObject() { return guard; }
        @Override public FeatureGuard getObject(Object... args) { return guard; }
        @Override public FeatureGuard getIfAvailable() { return guard; }
        @Override public FeatureGuard getIfUnique() { return guard; }
    }
}
