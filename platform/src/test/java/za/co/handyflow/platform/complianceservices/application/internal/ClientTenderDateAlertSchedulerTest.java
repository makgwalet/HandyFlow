package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClientTenderDateAlertSchedulerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final TenantId PAID = TenantId.generate();
    private static final TenantId LAPSED = TenantId.generate();

    @Mock ClientTenderRepository tenders;
    @Mock NotificationService notifications;
    @Mock TenantAdminRecipients admins;
    @Mock SchedulerLease lease;
    @Mock FeatureGuard guard;

    private ClientTender closingTomorrow(TenantId t) {
        return ClientTender.create(t, UUID.randomUUID(), "CTND-1", "Road upgrade", null, null, TODAY.plusDays(1), null, null, null, null, null, UUID.randomUUID());
    }

    @Test
    @DisplayName("a practice that no longer has the module gets no tender date alert; one that has still does")
    void needsTheModule() {
        ClientTenderDateAlertScheduler s = new ClientTenderDateAlertScheduler(tenders, notifications, admins, lease, guard);
        when(tenders.findPreparingWithDatesAcrossTenants(TODAY.minusDays(1), TODAY.plusDays(7))).thenReturn(List.of(closingTomorrow(PAID), closingTomorrow(LAPSED)));
        when(guard.hasModuleFor(PAID, "complianceservices")).thenReturn(true);
        when(guard.hasModuleFor(LAPSED, "complianceservices")).thenReturn(false);
        when(admins.resolveTenantAdmins(PAID)).thenReturn(List.of(Recipient.user(UUID.randomUUID(), "Owner", "o@example.org", null)));

        assertThat(s.run(TODAY)).isEqualTo(1);

        verify(admins, never()).resolveTenantAdmins(LAPSED);
        verify(notifications).send(any(NotificationRequest.class));
    }

    @Test
    @DisplayName("the nightly run goes through the lease, so two servers never both send")
    void usesTheLease() {
        ClientTenderDateAlertScheduler s = new ClientTenderDateAlertScheduler(tenders, notifications, admins, lease, guard);
        s.checkClientTenderDates();
        verify(lease).runExclusively(org.mockito.ArgumentMatchers.eq("cs-tender-date-alert"), any(), any());
        verify(tenders, never()).findPreparingWithDatesAcrossTenants(any(), any());   // nothing runs unless the lease hands it over
    }
}
