package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BkClientAccessRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void staffWhoSeeAllReachEveryClient() { assertTrue(BkClientAccessRules.canAccess(true, Set.of(), A)); }
    @Test void othersReachOnlyAssignedClients() {
        assertTrue(BkClientAccessRules.canAccess(false, Set.of(A), A));
        assertFalse(BkClientAccessRules.canAccess(false, Set.of(A), B));
        assertFalse(BkClientAccessRules.canAccess(false, Set.of(A), null));
    }
    @Test void listsAreFiltered() {
        assertEquals(List.of("a"), BkClientAccessRules.visible(false, Set.of(A), List.of("a", "b"), s -> s.equals("a") ? A : B));
        assertEquals(2, BkClientAccessRules.visible(true, Set.of(), List.of("a", "b"), s -> A).size());
    }
    @Test void clientUrlsAreRecognised() {
        assertEquals(A, BkClientAccessRules.clientIdIn("/api/v1/bookkeeping/clients/" + A + "/bank-transactions/import"));
        assertEquals(A, BkClientAccessRules.clientIdIn("/api/v1/bookkeeping/clients/" + A));
        assertNull(BkClientAccessRules.clientIdIn("/api/v1/bookkeeping/clients"));
        assertNull(BkClientAccessRules.clientIdIn("/api/v1/bookkeeping/portal/me/invoices"));
    }
    @Test void entityUrlsAreTracedToATable() {
        String[] r = BkClientAccessRules.resourceIn("/api/v1/bookkeeping/periods/" + B + "/close");
        assertEquals("periods", r[0]); assertEquals(B.toString(), r[1]);
        assertNull(BkClientAccessRules.resourceIn("/api/v1/bookkeeping/portal/" + B));
        assertNull(BkClientAccessRules.resourceIn("/api/v1/bookkeeping/clients/" + B));
    }
    @Test void assignmentRoles() {
        assertNull(BkClientAccessRules.assignProblem("REVIEWER", false));
        assertNotNull(BkClientAccessRules.assignProblem("PARTNER", false));
        assertNotNull(BkClientAccessRules.assignProblem("REVIEWER", true));
    }
}
