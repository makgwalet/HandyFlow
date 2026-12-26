package za.co.handyflow.platform.billing.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.EntitlementSwitches;
import za.co.handyflow.platform.billing.dto.MyAccessResponse;
import za.co.handyflow.platform.billing.dto.MyAccessResponse.ModuleAccess;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class MyAccessServiceTest {

    private static MyAccessResponse ask(EntitlementSnapshot s, EntitlementSwitches on) {
        return new MyAccessService(t -> s, on, "fuel"::equals).of(TenantId.of(TENANT), List.of());
    }

    private static ModuleAccess module(MyAccessResponse r, String key) { return r.modules().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(); }

    @Test @DisplayName("Only a module that is refused today is closed; a reported one stays open")
    void open() {
        MyAccessResponse r = ask(company(active()), ALL_OFF);
        assertFalse(module(r, "fuel").open());
        assertTrue(module(r, "hr").open());
        assertTrue(module(r, "crm").open());
        assertEquals(EntitlementState.Access.FULL, r.accountAccess());
    }

    @Test @DisplayName("Read-only shows only when the stages are on; until then the state is still told")
    void readOnly() {
        MyAccessResponse on = ask(inState(EntitlementState.READ_ONLY), ALL_ON);
        assertTrue(module(on, "hr").open());
        assertTrue(module(on, "hr").readOnly());
        assertEquals(EntitlementState.Access.READ_ONLY, on.accountAccess());
        MyAccessResponse off = ask(inState(EntitlementState.READ_ONLY), ALL_OFF);
        assertEquals(EntitlementState.READ_ONLY, off.state());
        assertFalse(off.stagesOn());
        assertFalse(module(off, "hr").readOnly());
        assertFalse(module(ask(inState(EntitlementState.RESTRICTED), ALL_ON), "hr").open());
    }
}
