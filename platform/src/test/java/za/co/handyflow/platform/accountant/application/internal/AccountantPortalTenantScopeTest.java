package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.accountant.domain.model.AccClient;
import za.co.handyflow.platform.accountant.domain.model.AccPortalAccessGrant;
import za.co.handyflow.platform.accountant.domain.repository.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Everything the portal reads for a client is looked up inside the tenant named on the access grant. */
@ExtendWith(MockitoExtension.class)
class AccountantPortalTenantScopeTest {
    @Mock AccPortalAccessGrantRepository grantRepo;
    @Mock AccClientRepository clientRepo;
    @Mock FeeNoteRepository feeNoteRepo;
    @Mock AccPaymentReceivedRepository paymentRepo;
    @Mock AccDocumentRequestRepository requestRepo;
    @Mock TaxDeadlineRepository deadlineRepo;
    @InjectMocks AccountantPortalDataService service;

    UUID portalUser = UUID.randomUUID(), client = UUID.randomUUID(), tenant = UUID.randomUUID();

    private AccPortalAccessGrant grant() {
        AccPortalAccessGrant g = mock(AccPortalAccessGrant.class);
        when(g.getTenantId()).thenReturn(tenant);
        return g;
    }

    private AccClient clientOf(UUID tenantId) {
        AccClient c = mock(AccClient.class);
        when(c.getTenantId()).thenReturn(TenantId.of(tenantId));
        lenient().when(c.getId()).thenReturn(client);
        lenient().when(c.getTradingName()).thenReturn("Dlamini Trading");
        return c;
    }

    @Test void feeNotesAreReadInsideTheGrantsTenant() {
        when(grantRepo.findActiveGrant(portalUser, client)).thenReturn(Optional.of(grant()));
        when(clientRepo.findById(client)).thenReturn(Optional.of(clientOf(tenant)));
        Page<za.co.handyflow.platform.accountant.domain.model.FeeNote> empty = new PageImpl<>(List.of());
        when(feeNoteRepo.findByTenantAndClient(eq(tenant), eq(client), any(Pageable.class))).thenReturn(empty);
        assertTrue(service.getMyFeeNotes(portalUser, client).isEmpty());
        verify(feeNoteRepo, never()).findByClient(any(), any());
    }

    @Test void homeSummaryUsesTenantScopedTotalsAndCounts() {
        AccPortalAccessGrant g = grant();
        when(g.getClientId()).thenReturn(client);
        when(grantRepo.findActiveGrantsForUser(portalUser)).thenReturn(List.of(g));
        when(clientRepo.findById(client)).thenReturn(Optional.of(clientOf(tenant)));
        when(feeNoteRepo.sumOutstandingTotalByTenantAndClient(tenant, client)).thenReturn(new BigDecimal("1000"));
        when(paymentRepo.sumPaidAgainstOutstandingByTenantAndClient(tenant, client)).thenReturn(new BigDecimal("400"));
        when(requestRepo.countOpenByTenantAndClient(tenant, client)).thenReturn(2L);
        when(deadlineRepo.countUpcomingByTenantAndClient(eq(tenant), eq(client), any())).thenReturn(3L);
        var out = service.getMyClients(portalUser);
        assertEquals(1, out.size());
        assertEquals(new BigDecimal("600"), out.get(0).outstandingBalance());
        verify(feeNoteRepo, never()).sumOutstandingTotalByClient(any());
        verify(deadlineRepo, never()).countUpcomingByClient(any(), any());
    }

    @Test void aClientFromAnotherTenantIsNotShown() {
        AccPortalAccessGrant g = grant();
        when(g.getClientId()).thenReturn(client);
        when(grantRepo.findActiveGrantsForUser(portalUser)).thenReturn(List.of(g));
        when(clientRepo.findById(client)).thenReturn(Optional.of(clientOf(UUID.randomUUID())));
        assertTrue(service.getMyClients(portalUser).isEmpty());
        verifyNoInteractions(feeNoteRepo, paymentRepo, deadlineRepo);
    }
}
