package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.DriverRepository;
import za.co.handyflow.platform.fleet.domain.repository.TripRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** The daily compliance sweep (audit E6): expired is never silent, and only one node runs it. */
@ExtendWith(MockitoExtension.class)
class FleetSchedulerAlertsTest {
    static final TenantId TENANT = TenantId.of(UUID.randomUUID());

    @Mock VehicleRepository vehicleRepository;
    @Mock TripRepository tripRepository;
    @Mock DriverRepository driverRepository;
    @Mock NotificationService notificationService;
    @Mock TenantAdminRecipients tenantAdminRecipients;
    @Mock SchedulerLease lease;
    @InjectMocks FleetNotificationScheduler scheduler;

    @org.junit.jupiter.api.BeforeEach
    void setUp() { org.springframework.test.util.ReflectionTestUtils.setField(scheduler, "lease", lease); }

    private Vehicle vehicleWithRoadworthy(LocalDate expiry) {
        Vehicle v = mock(Vehicle.class);
        lenient().when(v.getId()).thenReturn(UUID.randomUUID());
        lenient().when(v.getTenantId()).thenReturn(TENANT);
        lenient().when(v.getRegistration()).thenReturn("JK 17 LP GP");
        lenient().when(v.getRoadworthyExpiry()).thenReturn(expiry);
        return v;
    }

    private void leaseRunsTask() {
        when(lease.runExclusively(anyString(), any(), any(Runnable.class))).thenAnswer(i -> { ((Runnable) i.getArgument(2)).run(); return true; });
    }

    @Test
    void anExpiredRoadworthyIsReportedOnTheWeeklyReminderDay() {
        leaseRunsTask();
        Vehicle vehicle = vehicleWithRoadworthy(LocalDate.now().minusDays(14));   // build the mock before stubbing, never inside the when(...)
        when(vehicleRepository.findAllActiveExcludingStatus(any())).thenReturn(List.of(vehicle));
        when(tenantAdminRecipients.resolveTenantAdmins(TENANT)).thenReturn(List.of(Recipient.external("Admin", "a@x.test", null)));
        scheduler.checkComplianceExpiry();
        ArgumentCaptor<NotificationRequest> sent = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(notificationService).send(sent.capture());
        assertThat(sent.getValue().title()).contains("EXPIRED 14 days ago").contains("JK 17 LP GP");
    }

    @Test
    void theDayItExpiresIsReported() {
        leaseRunsTask();
        Vehicle vehicle = vehicleWithRoadworthy(LocalDate.now());   // build the mock before stubbing, never inside the when(...)
        when(vehicleRepository.findAllActiveExcludingStatus(any())).thenReturn(List.of(vehicle));
        when(tenantAdminRecipients.resolveTenantAdmins(TENANT)).thenReturn(List.of(Recipient.external("Admin", "a@x.test", null)));
        scheduler.checkComplianceExpiry();
        verify(notificationService).send(any());
    }

    @Test
    void anOrdinaryDayIsQuiet() {
        leaseRunsTask();
        Vehicle vehicle = vehicleWithRoadworthy(LocalDate.now().plusDays(45));   // build the mock before stubbing, never inside the when(...)
        when(vehicleRepository.findAllActiveExcludingStatus(any())).thenReturn(List.of(vehicle));
        scheduler.checkComplianceExpiry();
        verify(notificationService, never()).send(any());
    }

    @Test
    void aNodeThatDoesNotHoldTheLeaseSendsNothing() {
        when(lease.runExclusively(anyString(), any(), any(Runnable.class))).thenReturn(false);
        scheduler.checkComplianceExpiry();
        verifyNoInteractions(vehicleRepository, notificationService);
    }
}
