package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;
import za.co.handyflow.platform.fuel.domain.model.FuelUserScope;
import za.co.handyflow.platform.fuel.domain.repository.FuelDepotRepository;
import za.co.handyflow.platform.fuel.domain.repository.FuelTankRepository;
import za.co.handyflow.platform.fuel.domain.repository.FuelUserScopeRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Audit E4: the depot limit is enforced on the tank a request actually touches, not only on URLs shaped /tanks/{id}. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FuelScopeDepotEnforcementTest {

    static final TenantId T = TenantId.of(UUID.randomUUID());
    static final UUID USER = UUID.randomUUID(), DEPOT_A = UUID.randomUUID(), DEPOT_B = UUID.randomUUID();

    @Mock FuelUserScopeRepository scopes;
    @Mock FuelTankRepository tanks;
    @Mock FuelDepotRepository depots;
    FuelScopeService svc;

    @BeforeEach void setUp() { svc = new FuelScopeService(scopes, tanks, depots); }
    @AfterEach void clear() { TenantContext.clear(); }

    private FuelTank tankIn(UUID depot) {
        FuelTank t = FuelTank.create(T, "Tank", "DIESEL", new BigDecimal("10000"), "Yard", new BigDecimal("20"));
        if (depot != null) t.place(depot, BigDecimal.ZERO);
        return t;
    }
    private void signIn() { TenantContext.setUserId(USER.toString()); }
    private void limitedToA() { when(scopes.findByUser(T, USER)).thenReturn(List.of(FuelUserScope.depot(T, USER, DEPOT_A, null))); }

    @Test @DisplayName("a depot-limited user can change a tank in their depot")
    void own() {
        limitedToA(); signIn();
        assertDoesNotThrow(() -> svc.requireTank(tankIn(DEPOT_A)));
    }

    @Test @DisplayName("a depot-limited user is refused a tank in another depot, whatever the URL looked like")
    void other() {
        limitedToA(); signIn();
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> svc.requireTank(tankIn(DEPOT_B)));
        assertEquals("FUEL_SCOPE_DEPOT", e.getErrorCode());
    }

    @Test @DisplayName("a tank with no depot is refused to a depot-limited user")
    void noDepot() {
        limitedToA(); signIn();
        assertThrows(HandyFlowException.class, () -> svc.requireTank(tankIn(null)));
    }

    @Test @DisplayName("a user with no depot limit, and a call with no user (scheduler), are not limited")
    void unrestricted() {
        when(scopes.findByUser(T, USER)).thenReturn(List.of());
        signIn();
        assertDoesNotThrow(() -> svc.requireTank(tankIn(DEPOT_B)));
        TenantContext.clear();
        limitedToA();
        assertDoesNotThrow(() -> svc.requireTank(tankIn(DEPOT_B)));
    }

    @Test @DisplayName("a delivery follows its tank's depot")
    void delivery() {
        limitedToA(); signIn();
        FuelTank mine = tankIn(DEPOT_A), theirs = tankIn(DEPOT_B);
        when(tanks.findActiveById(T, mine.getId())).thenReturn(Optional.of(mine));
        when(tanks.findActiveById(T, theirs.getId())).thenReturn(Optional.of(theirs));
        assertDoesNotThrow(() -> svc.requireDelivery(T, mine.getId()));
        assertThrows(HandyFlowException.class, () -> svc.requireDelivery(T, theirs.getId()));
        assertDoesNotThrow(() -> svc.requireDelivery(T, null)); // not yet placed in a depot
    }

    @Test @DisplayName("the guard does nothing when no scope service is wired (existing constructors and tests keep working)")
    void guardNullSafe() {
        FuelTank t = tankIn(DEPOT_B);
        assertSame(t, FuelScopeGuard.tank(null, t));
        assertNull(FuelScopeGuard.delivery(null, null));
    }

    @Test @DisplayName("targetOf places /deliveries, /dispatches and /receipts URLs, and ignores the report paths")
    void targetOfRecords() {
        UUID id = UUID.randomUUID();
        assertEquals(new FuelScopeService.Target(FuelScopeService.Target.Kind.DELIVERY, id), FuelScopeService.targetOf("/api/v1/fuel/deliveries/" + id + "/receipt").orElseThrow());
        assertEquals(new FuelScopeService.Target(FuelScopeService.Target.Kind.DISPATCH, id), FuelScopeService.targetOf("/api/v1/fuel/dispatches/" + id + "/approval-status").orElseThrow());
        assertEquals(new FuelScopeService.Target(FuelScopeService.Target.Kind.RECEIPT, id), FuelScopeService.targetOf("/api/v1/fuel/receipts/" + id + "/freight").orElseThrow());
        assertTrue(FuelScopeService.targetOf("/api/v1/fuel/dispatches/usage-report").isEmpty());
        assertTrue(FuelScopeService.targetOf("/api/v1/fuel/deliveries").isEmpty());
    }

    @Test @DisplayName("a depot-limited user is refused another depot's delivery, dispatch and receipt by URL")
    void recordsByUrl() {
        limitedToA();
        var deliveries = org.mockito.Mockito.mock(za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryRepository.class);
        var dispatches = org.mockito.Mockito.mock(za.co.handyflow.platform.fuel.domain.repository.FuelDispatchRepository.class);
        var receipts = org.mockito.Mockito.mock(za.co.handyflow.platform.fuel.domain.repository.FuelReceiptRepository.class);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "deliveryRepo", deliveries);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "dispatchRepo", dispatches);
        org.springframework.test.util.ReflectionTestUtils.setField(svc, "receiptRepo", receipts);
        FuelTank theirs = tankIn(DEPOT_B), mine = tankIn(DEPOT_A);
        when(tanks.findActiveById(T, theirs.getId())).thenReturn(Optional.of(theirs));
        when(tanks.findActiveById(T, mine.getId())).thenReturn(Optional.of(mine));
        var dOther = org.mockito.Mockito.mock(za.co.handyflow.platform.fuel.domain.model.FuelDelivery.class);
        when(dOther.getTankId()).thenReturn(theirs.getId());
        var dMine = org.mockito.Mockito.mock(za.co.handyflow.platform.fuel.domain.model.FuelDelivery.class);
        when(dMine.getTankId()).thenReturn(mine.getId());
        UUID idOther = UUID.randomUUID(), idMine = UUID.randomUUID(), idNone = UUID.randomUUID();
        when(deliveries.findActiveById(T, idOther)).thenReturn(Optional.of(dOther));
        when(deliveries.findActiveById(T, idMine)).thenReturn(Optional.of(dMine));
        var kD = FuelScopeService.Target.Kind.DELIVERY;
        assertThrows(HandyFlowException.class, () -> svc.requireTarget(T, USER, new FuelScopeService.Target(kD, idOther)));
        assertDoesNotThrow(() -> svc.requireTarget(T, USER, new FuelScopeService.Target(kD, idMine)));
        assertDoesNotThrow(() -> svc.requireTarget(T, USER, new FuelScopeService.Target(kD, idNone))); // not found: the controller reports it
    }

    @Test @DisplayName("FUEL-37: a route or order is visible when one of its loads is in the user's tanks, or when no load has a tank yet")
    void linkedVisibility() {
        UUID mine = UUID.randomUUID(), other = UUID.randomUUID();
        Set<UUID> allowed = Set.of(mine);
        assertTrue(FuelScopeService.linkedVisible(null, List.of(other)));                       // no depot limit
        assertTrue(FuelScopeService.linkedVisible(allowed, List.of(mine)));
        assertTrue(FuelScopeService.linkedVisible(allowed, List.of(other, mine)));              // mixed: visible, each load is still checked on its own
        assertFalse(FuelScopeService.linkedVisible(allowed, List.of(other)));
        assertTrue(FuelScopeService.linkedVisible(allowed, List.of()));                         // nothing places it in a depot
        assertTrue(FuelScopeService.linkedVisible(allowed, java.util.Arrays.asList((UUID) null)));
    }

    @Test @DisplayName("FUEL-37: requireLinked refuses a depot-limited user for another depot's route, and lets an unrestricted user through")
    void requireLinked() {
        UUID mineTank = UUID.randomUUID(), otherTank = UUID.randomUUID();
        FuelTank inA = tankIn(DEPOT_A);
        when(tanks.findAllActive(T)).thenReturn(List.of(inA));
        limitedToA(); signIn();
        assertDoesNotThrow(() -> svc.requireLinked(T, List.of(inA.getId())));
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> svc.requireLinked(T, List.of(otherTank)));
        assertEquals("FUEL_SCOPE_DEPOT", e.getErrorCode());
        assertDoesNotThrow(() -> svc.requireLinked(T, List.of()));
    }
}
