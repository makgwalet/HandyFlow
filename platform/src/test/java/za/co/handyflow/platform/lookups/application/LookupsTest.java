package za.co.handyflow.platform.lookups.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.billing.EntitlementSamples;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Everything that is decided before a row is read. The rows themselves are in PagedListsIntegrationTest. */
class LookupsTest {

    private static final TenantId T = TenantId.of(UUID.randomUUID());

    private record Fake(String kind, String module) implements LookupProvider {
        @Override public boolean mayRead(TenantId t, Set<String> held, UUID user) { return LookupProvider.any(held, "THING_READ"); }
        @Override public Lookup lookup(TenantId t, Set<String> held, UUID user) { throw new AssertionError("no row may be looked for"); }
    }

    private final Lookups lookups = new Lookups(List.of(new Fake("things", null), new Fake("sold", "warehousing")), new ListPages(null),
            new FeatureGuard(t -> EntitlementSamples.company(EntitlementSamples.active()), EntitlementSamples.ALL_ON));

    @Test @DisplayName("A kind that does not exist is 404")
    void unknown() {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> lookups.find("nothing", T, Set.of("THING_READ"), null, null, null, null));
        assertEquals(404, e.getStatus().value());
    }

    @Test @DisplayName("Without the right to read the record there is nothing to choose, also not by id")
    void right() {
        assertThrows(AccessDeniedException.class, () -> lookups.find("things", T, Set.of("OTHER_READ"), null, "a", null, null));
        assertThrows(AccessDeniedException.class, () -> lookups.find("things", T, Set.of(), null, null, null, List.of(UUID.randomUUID())));
    }

    @Test @DisplayName("A company without the module is refused by the module")
    void module() {
        TenantContext.setTenantId(T.getValue().toString());
        try {
            ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> lookups.find("sold", T, Set.of("THING_READ"), null, null, null, null));
            assertEquals(403, e.getStatusCode().value());
        } finally { TenantContext.clear(); }
    }

    @Test @DisplayName("At most 200 ids at a time")
    void many() {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> lookups.find("things", T, Set.of("THING_READ"), null, null, null, Collections.nCopies(201, UUID.randomUUID())));
        assertEquals("VALIDATION_FAILED", e.getErrorCode());
    }

    @Test @DisplayName("Two modules cannot give the same kind")
    void twice() {
        assertThrows(IllegalStateException.class, () -> new Lookups(List.of(new Fake("things", null), new Fake("things", null)), new ListPages(null), null));
    }
}
