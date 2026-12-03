package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.accountant.domain.model.AccPortalAccessGrant;
import za.co.handyflow.platform.accountant.domain.model.TaxDeadline;
import za.co.handyflow.platform.accountant.domain.repository.AccPortalAccessGrantRepository;
import za.co.handyflow.platform.accountant.domain.repository.TaxDeadlineRepository;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A portal user only ever sees deadlines of their own client, looked up inside the grant's own tenant. */
@ExtendWith(MockitoExtension.class)
class AccountantPortalDeadlinesTest {
    @Mock AccPortalAccessGrantRepository grantRepo;
    @Mock TaxDeadlineRepository deadlineRepo;
    @InjectMocks AccountantPortalDataService service;

    UUID portalUser = UUID.randomUUID(), client = UUID.randomUUID(), tenant = UUID.randomUUID();

    @Test void deadlinesAreLookedUpByTheGrantsTenantAndClient() {
        AccPortalAccessGrant grant = mock(AccPortalAccessGrant.class);
        when(grant.getTenantId()).thenReturn(tenant);
        when(grantRepo.findActiveGrant(portalUser, client)).thenReturn(Optional.of(grant));
        TaxDeadline d = TaxDeadline.create(tenant, client, "VAT201", 2026, 11, LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31));
        when(deadlineRepo.findByTenantAndClient(tenant, client)).thenReturn(List.of(d));
        var out = service.getMyTaxDeadlines(portalUser, client);
        assertEquals(1, out.size());
        assertEquals("VAT return", out.get(0).friendlyLabel());
        verify(deadlineRepo, never()).findByClient(any());
    }

    @Test void noActiveGrantMeansNoAccessAndNoLookup() {
        when(grantRepo.findActiveGrant(portalUser, client)).thenReturn(Optional.empty());
        assertThrows(HandyFlowException.class, () -> service.getMyTaxDeadlines(portalUser, client));
        verifyNoInteractions(deadlineRepo);
    }
}
