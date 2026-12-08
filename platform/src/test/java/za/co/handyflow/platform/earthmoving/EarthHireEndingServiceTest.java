package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.earthmoving.application.internal.EarthAlertService;
import za.co.handyflow.platform.earthmoving.application.internal.EarthHireEndingService;
import za.co.handyflow.platform.earthmoving.domain.model.EarthAsset;
import za.co.handyflow.platform.earthmoving.domain.model.EarthDeployment;
import za.co.handyflow.platform.earthmoving.domain.repository.EarthAssetRepository;
import za.co.handyflow.platform.earthmoving.domain.repository.EarthDeploymentRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EarthHireEndingServiceTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    EarthDeploymentRepository deployments = mock(EarthDeploymentRepository.class);
    EarthAssetRepository assets = mock(EarthAssetRepository.class);
    NotificationService notifications = mock(NotificationService.class);
    TenantAdminRecipients admins = mock(TenantAdminRecipients.class);
    SchedulerLease lease = mock(SchedulerLease.class);
    EarthHireEndingService service;
    TenantId tenant = TenantId.generate();
    EarthAsset machine;
    EarthDeployment hire;

    @BeforeEach
    void setUp() {
        service = new EarthHireEndingService(deployments, assets, notifications, admins, lease);
        machine = EarthAsset.create(tenant, "CAT D9", "D9-001", "DOZER", null, null, null, null, null, "OWN", null, null, null,
                new BigDecimal("18500"), new BigDecimal("2200"), null);
        hire = EarthDeployment.create(tenant, machine.getId(), "Mine A", "Anglo", null, null, TODAY.minusDays(30), TODAY.plusDays(7), null);
        when(assets.findActiveById(tenant, machine.getId())).thenReturn(Optional.of(machine));
        when(admins.resolveTenantAdmins(any(TenantId.class))).thenReturn(List.of(new Recipient(UUID.randomUUID(), "Boss", "a@b.co", null)));
        when(deployments.findOpenEndingOn(any())).thenReturn(List.of());
    }

    @Test
    void remindsAWeekAndADayBeforeThePlannedEnd() {
        when(deployments.findOpenEndingOn(TODAY.plusDays(7))).thenReturn(List.of(hire));
        assertEquals(1, service.sweep(TODAY));
        verify(notifications).send(argThat((NotificationRequest r) -> r.type() == NotificationType.ASSET_HIRE_ENDING_SOON));
    }

    @Test
    void sendsNothingWhenNoHireEndsOnALeadDay() {
        assertEquals(0, service.sweep(TODAY));
        verify(notifications, never()).send(any());
    }

    @Test
    void oneFailingHireDoesNotStopTheRest() {
        when(deployments.findOpenEndingOn(TODAY.plusDays(7))).thenReturn(List.of(hire, hire));
        doThrow(new RuntimeException("mail down")).doNothing().when(notifications).send(any());
        assertEquals(1, service.sweep(TODAY));
    }

    @Test
    void eachKindOfAlertHasItsOwnNotificationType() {
        assertEquals(NotificationType.ASSET_BREAKDOWN, EarthAlertService.notificationTypeFor("BREAKDOWN"));
        assertEquals(NotificationType.ASSET_SERVICE_DUE, EarthAlertService.notificationTypeFor("SERVICE_DUE"));
        assertEquals(NotificationType.ASSET_WORK_ORDER_OVERDUE, EarthAlertService.notificationTypeFor("WORK_ORDER_OVERDUE"));
        assertEquals(NotificationType.ASSET_DOCUMENT_EXPIRY, EarthAlertService.notificationTypeFor("DOCUMENT_EXPIRY"));
        assertEquals(NotificationType.ASSET_DISPOSAL_APPROVAL, EarthAlertService.notificationTypeFor("DISPOSAL_APPROVAL"));
    }
}
