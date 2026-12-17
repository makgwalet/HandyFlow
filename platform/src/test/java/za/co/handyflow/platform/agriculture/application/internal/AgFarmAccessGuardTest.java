package za.co.handyflow.platform.agriculture.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.RecordType;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AgFarmAccessGuardTest {

    static final String B = "/api/v1/agriculture";

    @Mock AgFarmAccessService access;
    @Mock AgFarmResolver resolver;

    final UUID tenant = UUID.randomUUID();
    final UUID mine = UUID.randomUUID();
    final UUID theirs = UUID.randomUUID();
    final UUID record = UUID.randomUUID();

    @BeforeEach void setUp() { TenantContext.setTenantId(tenant.toString()); }
    @AfterEach void tearDown() { TenantContext.clear(); }

    private AgFarmAccessGuard guard() { return new AgFarmAccessGuard(access, resolver); }

    private void restrictedTo(UUID... farms) { when(access.currentScope()).thenReturn(AgFarmAccessRules.restrictedTo(List.of(farms))); }

    @Test
    @DisplayName("an unrestricted user is never refused, and nothing is looked up")
    void unrestrictedPasses() {
        when(access.currentScope()).thenReturn(AgFarmAccessRules.UNRESTRICTED);
        assertDoesNotThrow(() -> guard().check("DELETE", B + "/farms/" + theirs, null));
        assertDoesNotThrow(() -> guard().check("POST", B + "/farms", null));
        assertDoesNotThrow(() -> guard().check("GET", B + "/dashboard", null));
        assertDoesNotThrow(() -> guard().check("GET", B + "/something-new", null));
        verifyNoInteractions(resolver);
    }

    @Test
    @DisplayName("no tenant in context: not this check's business")
    void noTenant() {
        TenantContext.clear();
        assertDoesNotThrow(() -> guard().check("GET", B + "/farms/" + theirs, null));
        verifyNoInteractions(access);
    }

    @Test
    @DisplayName("a restricted user may use their farm and gets a 404 for another")
    void farmRoutes() {
        restrictedTo(mine);
        assertDoesNotThrow(() -> guard().check("GET", B + "/farms/" + mine + "/animals", null));
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/farms/" + theirs + "/animals", null));
        assertThrows(ResourceNotFoundException.class, () -> guard().check("PUT", B + "/farms/" + theirs, null));
    }

    @Test
    @DisplayName("a record is allowed when its farm is allowed, and 404 when it is another farm's or does not exist")
    void recordRoutes() {
        restrictedTo(mine);
        when(resolver.farmOf(tenant, RecordType.ANIMAL, record)).thenReturn(Optional.of(mine));
        assertDoesNotThrow(() -> guard().check("GET", B + "/animals/" + record, null));
        when(resolver.farmOf(tenant, RecordType.ANIMAL, record)).thenReturn(Optional.of(theirs));
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/animals/" + record, null));
        when(resolver.farmOf(tenant, RecordType.ANIMAL, record)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/animals/" + record, null));
    }

    @Test
    @DisplayName("an audit list is refused if any one of its records is another farm's")
    void auditListChecksEveryId() {
        restrictedTo(mine);
        UUID second = UUID.randomUUID();
        when(resolver.farmOf(tenant, RecordType.ANIMAL, record)).thenReturn(Optional.of(mine));
        when(resolver.farmOf(tenant, RecordType.ANIMAL, second)).thenReturn(Optional.of(theirs));
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/audit/animals", record + "," + second));
        assertDoesNotThrow(() -> guard().check("GET", B + "/audit/animals", record.toString()));
    }

    @Test
    @DisplayName("restricted to no farms means every farm and record is refused")
    void noFarms() {
        restrictedTo();
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/farms/" + mine, null));
        when(resolver.farmOf(any(), any(), any())).thenReturn(Optional.of(mine));
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/groups/" + record, null));
    }

    @Test
    @DisplayName("shared catalogues and tenant-wide settings stay open to a restricted user")
    void exempt() {
        restrictedTo(mine);
        assertDoesNotThrow(() -> guard().check("GET", B + "/species", null));
        assertDoesNotThrow(() -> guard().check("POST", B + "/crop-types", null));
        assertDoesNotThrow(() -> guard().check("GET", B + "/finance/settings", null));
        assertDoesNotThrow(() -> guard().check("GET", B + "/suppliers", null));
    }

    @Test
    @DisplayName("a restricted user can list farms but not create one")
    void collection() {
        restrictedTo(mine);
        assertDoesNotThrow(() -> guard().check("GET", B + "/farms", null));
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> guard().check("POST", B + "/farms", null));
        assertEquals("AG_FARM_ACCESS_CREATE", e.getErrorCode());
    }

    @Test
    @DisplayName("the cross-farm summaries are let through: their services sum only the user's farms")
    void summaries() {
        restrictedTo(mine);
        for (String p : List.of("/dashboard", "/trends", "/profitability/overview")) assertDoesNotThrow(() -> guard().check("GET", B + p, null));
        verifyNoInteractions(resolver);
    }

    @Test
    @DisplayName("a URL the check cannot place is refused to a restricted user")
    void unknown() {
        restrictedTo(mine);
        assertThrows(ResourceNotFoundException.class, () -> guard().check("GET", B + "/brand-new/" + record, null));
    }

    @Test
    @DisplayName("a user limited to certain farms cannot change who may use which farm, not even their own list")
    void accessAdminIsNotForRestrictedUsers() {
        restrictedTo(mine);
        for (String method : List.of("GET", "PUT")) {
            HandyFlowException e = assertThrows(HandyFlowException.class, () -> guard().check(method, B + "/farm-access", null));
            assertEquals("AG_FARM_ACCESS_ADMIN", e.getErrorCode());
        }
    }
}
