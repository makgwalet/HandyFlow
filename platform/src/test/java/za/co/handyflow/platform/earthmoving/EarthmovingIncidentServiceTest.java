package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.earthmoving.application.internal.*;
import za.co.handyflow.platform.earthmoving.domain.model.*;
import za.co.handyflow.platform.earthmoving.domain.repository.*;
import za.co.handyflow.platform.earthmoving.dto.CreateIncidentRequest;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** P0-1: an incident that takes a hired-out machine out of service must also end its hire. */
class EarthmovingIncidentServiceTest {
    EarthmovingIncidentRepository incidents = mock(EarthmovingIncidentRepository.class);
    EarthAssetRepository assets = mock(EarthAssetRepository.class);
    NotificationService notifications = mock(NotificationService.class);
    TenantAdminRecipients admins = mock(TenantAdminRecipients.class);
    EarthStatusEventRepository events = mock(EarthStatusEventRepository.class);
    EarthWorkOrderService workOrders = mock(EarthWorkOrderService.class);
    EarthAlertService alerts = mock(EarthAlertService.class);
    EarthSiteService sites = mock(EarthSiteService.class);
    AuditTrailFacade trail = mock(AuditTrailFacade.class);
    EarthDeploymentRepository deployments = mock(EarthDeploymentRepository.class);
    EarthmovingAccess access = new EarthmovingAccess() { @Override public boolean has(String a) { return true; } };

    EarthmovingIncidentService service;
    TenantId tenant = TenantId.generate();
    UUID actor = UUID.randomUUID();
    EarthAsset machine;

    @BeforeEach
    void setUp() {
        service = new EarthmovingIncidentService(incidents, assets, notifications, admins, access, events, workOrders, alerts, sites, trail, deployments);
        machine = EarthAsset.create(tenant, "CAT D9", "D9-001", "DOZER", null, null, null, null, null, "OWN", null, null, null,
                new BigDecimal("18500"), new BigDecimal("2200"), null);
        when(assets.findActiveById(tenant, machine.getId())).thenReturn(Optional.of(machine));
        when(assets.save(any())).thenAnswer(i -> i.getArgument(0));
        when(incidents.save(any())).thenAnswer(i -> i.getArgument(0));
        when(admins.resolveTenantAdmins(any(TenantId.class))).thenReturn(List.of());
        UUID supervisor = UUID.randomUUID();
        when(sites.supervisorForAsset(any(), any())).thenReturn(Optional.of(supervisor));
        when(deployments.closeOpen(any(), any(), any())).thenReturn(true);
    }

    private CreateIncidentRequest incident(String type) {
        return new CreateIncidentRequest(machine.getId(), type, "HIGH", "Hydraulic hose burst", null, null, "Mine A", null, null);
    }

    @Test
    void breakdownOnADeployedMachineEndsItsHire() {
        machine.deployTo("Mine A", "Anglo");
        service.reportIncident(tenant, incident("BREAKDOWN"), actor);
        assertEquals(AssetStatus.BREAKDOWN, machine.getStatus());
        verify(deployments).closeOpen(tenant, machine.getId(), "BREAKDOWN");
    }

    @Test
    void accidentOnADeployedMachineEndsItsHire() {
        machine.deployTo("Mine A", "Anglo");
        service.reportIncident(tenant, incident("ACCIDENT"), actor);
        verify(deployments).closeOpen(tenant, machine.getId(), "BREAKDOWN");
    }

    @Test
    void siteSupervisorIsLookedUpBeforeTheHireCloses() {
        machine.deployTo("Mine A", "Anglo");
        service.reportIncident(tenant, incident("BREAKDOWN"), actor);
        var order = inOrder(sites, deployments);
        order.verify(sites).supervisorForAsset(tenant, machine.getId());
        order.verify(deployments).closeOpen(tenant, machine.getId(), "BREAKDOWN");
    }

    @Test
    void breakdownOnAnIdleMachineClosesNothing() {
        service.reportIncident(tenant, incident("BREAKDOWN"), actor);
        assertEquals(AssetStatus.BREAKDOWN, machine.getStatus());
        verify(deployments, never()).closeOpen(any(), any(), any());
    }

    @Test
    void anIncidentThatDoesNotStopTheMachineLeavesTheHireAlone() {
        machine.deployTo("Mine A", "Anglo");
        service.reportIncident(tenant, incident("NEAR_MISS"), actor);
        assertEquals(AssetStatus.DEPLOYED, machine.getStatus());
        verify(deployments, never()).closeOpen(any(), any(), any());
    }
}
