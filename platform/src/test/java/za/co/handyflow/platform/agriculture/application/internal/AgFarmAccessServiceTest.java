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
import za.co.handyflow.platform.agriculture.domain.model.AgFarm;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmAccess;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmScope;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmAccessRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmScopeRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AgFarmAccessServiceTest {

    @Mock AgFarmScopeRepository scopes;
    @Mock AgFarmAccessRepository access;
    @Mock AgFarmRepository farms;

    final UUID tenant = UUID.randomUUID();
    final UUID actor = UUID.randomUUID();
    final UUID user = UUID.randomUUID();
    final UUID farmA = UUID.randomUUID();
    final UUID farmB = UUID.randomUUID();
    TenantId tid;

    @BeforeEach void setUp() {
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(actor.toString());
        tid = TenantId.of(tenant);
    }

    @AfterEach void tearDown() { TenantContext.setImpersonation(false); TenantContext.clear(); }

    private AgFarmAccessService service() { return new AgFarmAccessService(scopes, access, farms); }

    @Test
    @DisplayName("a user with no row may use every farm")
    void noRowMeansUnrestricted() {
        when(scopes.findForUser(tid, user)).thenReturn(Optional.empty());
        Scope s = service().scopeOf(user);
        assertFalse(s.restricted());
        verify(access, never()).findFarmIdsForUser(any(), any());
    }

    @Test
    @DisplayName("a restricted user gets the stored farms")
    void restrictedGetsList() {
        when(scopes.findForUser(tid, user)).thenReturn(Optional.of(AgFarmScope.create(tid, user, true, actor)));
        when(access.findFarmIdsForUser(tid, user)).thenReturn(List.of(farmA));
        Scope s = service().scopeOf(user);
        assertTrue(s.restricted());
        assertEquals(java.util.Set.of(farmA), s.farmIds());
    }

    @Test
    @DisplayName("restricted with an empty list means no farms")
    void restrictedEmpty() {
        when(scopes.findForUser(tid, user)).thenReturn(Optional.of(AgFarmScope.create(tid, user, true, actor)));
        when(access.findFarmIdsForUser(tid, user)).thenReturn(List.of());
        Scope s = service().scopeOf(user);
        assertTrue(s.restricted());
        assertTrue(s.farmIds().isEmpty());
    }

    @Test
    @DisplayName("a support (impersonation) session is not restricted and reads nothing")
    void supportSessionIsUnrestricted() {
        TenantContext.setImpersonation(true);
        assertFalse(service().currentScope().restricted());
        verifyNoInteractions(scopes, access);
    }

    @Test
    @DisplayName("setting a farm that is not an active farm of this tenant is refused and stores nothing")
    void unknownFarmIsRefused() {
        when(farms.findActiveById(tid, farmA)).thenReturn(Optional.of(mock(AgFarm.class)));
        when(farms.findActiveById(tid, farmB)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service().setScope(user, true, List.of(farmA, farmB)));
        verify(scopes, never()).save(any());
        verify(access, never()).save(any());
        verify(access, never()).deleteForUser(any(), any());
    }

    @Test
    @DisplayName("setting a list stores the flag and one row per distinct farm, replacing the old list")
    void setsList() {
        when(farms.findActiveById(eq(tid), any())).thenReturn(Optional.of(mock(AgFarm.class)));
        when(scopes.findForUser(tid, user)).thenReturn(Optional.empty());
        Scope s = service().setScope(user, true, java.util.Arrays.asList(farmA, farmA, null, farmB));
        assertTrue(s.restricted());
        assertEquals(java.util.Set.of(farmA, farmB), s.farmIds());
        verify(access).deleteForUser(tid, user);
        verify(access, times(2)).save(any(AgFarmAccess.class));
        verify(scopes).save(any(AgFarmScope.class));
    }

    @Test
    @DisplayName("turning restriction off clears the list and stores no farms, even if some were sent")
    void unrestrictClears() {
        AgFarmScope existing = AgFarmScope.create(tid, user, true, actor);
        when(scopes.findForUser(tid, user)).thenReturn(Optional.of(existing));
        Scope s = service().setScope(user, false, List.of(farmA));
        assertFalse(s.restricted());
        assertFalse(existing.isRestricted());
        verify(access).deleteForUser(tid, user);
        verify(access, never()).save(any());
        verify(farms, never()).findActiveById(any(), any());
    }
}
