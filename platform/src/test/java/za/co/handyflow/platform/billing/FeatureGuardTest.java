package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class FeatureGuardTest {

    static final TenantId T = TenantId.of(TENANT);

    @BeforeEach void signIn() { TenantContext.setTenantId(TENANT.toString()); }

    @AfterEach void clear() { TenantContext.clear(); }

    private static FeatureGuard guard(EntitlementSnapshot s, EntitlementSwitches on) { return new FeatureGuard(t -> s, on); }

    @Test @DisplayName("hasModuleFor is true for an open account that holds the module, false when it does not")
    void entitled() {
        FeatureGuard g = guard(company(active(), row("fuel", "ACTIVE", 349)), ALL_OFF);
        assertTrue(g.hasModuleFor(T, "fuel"));
        assertFalse(g.hasModuleFor(T, "fleet"));
    }

    @Test @DisplayName("hasModuleFor is false for a suspended or cancelled company even if it holds the module, and with no tenant")
    void suspendedOrCancelled() {
        assertFalse(guard(inState(EntitlementState.READ_ONLY), ALL_OFF).hasModuleFor(T, "fleet"));
        assertFalse(guard(inState(EntitlementState.CANCELLING), ALL_OFF).hasModuleFor(T, "fleet"));
        assertFalse(guard(inState(EntitlementState.READ_ONLY), ALL_ON).hasModuleFor(T, "fleet"));   // it may be read, not written into
        assertFalse(guard(inState(EntitlementState.ACTIVE), ALL_OFF).hasModuleFor(null, "fleet"));
    }

    @Test @DisplayName("Refusals: 403 for a module that is not held, 402 for a locked account")
    void refusalsToday() {
        ResponseStatusException notHeld = assertThrows(ResponseStatusException.class, () -> guard(inState(EntitlementState.ACTIVE), ALL_OFF).requireModule("clinic"));
        assertEquals(HttpStatus.FORBIDDEN, notHeld.getStatusCode());
        assertTrue(notHeld.getMessage().contains("'clinic'"));
        ResponseStatusException locked = assertThrows(ResponseStatusException.class, () -> guard(inState(EntitlementState.READ_ONLY), ALL_OFF).requireModule("fleet"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, locked.getStatusCode());
        guard(inState(EntitlementState.PAST_DUE), ALL_OFF).requireModule("fleet");
    }

    @Test @DisplayName("Stages on: 402 with its own code for read-only and for restricted")
    void refusalCodes() {
        HandyFlowException readOnly = assertThrows(HandyFlowException.class, () -> guard(inState(EntitlementState.READ_ONLY), ALL_ON).requireModule("fleet"));
        assertEquals("SUBSCRIPTION_READ_ONLY", readOnly.getErrorCode());
        assertEquals(HttpStatus.PAYMENT_REQUIRED, readOnly.getStatus());
        HandyFlowException restricted = assertThrows(HandyFlowException.class, () -> guard(inState(EntitlementState.RESTRICTED), ALL_ON).requireAccount("projects"));
        assertEquals("SUBSCRIPTION_RESTRICTED", restricted.getErrorCode());
    }
}
