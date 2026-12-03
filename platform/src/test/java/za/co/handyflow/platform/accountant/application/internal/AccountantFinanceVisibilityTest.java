package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.accountant.domain.model.AccClient;
import za.co.handyflow.platform.accountant.domain.repository.*;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Without finance read, the dashboard and client detail leave out WIP, debtors, fee notes and journals, and say so. */
@ExtendWith(MockitoExtension.class)
class AccountantFinanceVisibilityTest {
    @Mock AccClientRepository clientRepo;
    @Mock TaxDeadlineRepository deadlineRepo;
    @Mock TimeEntryRepository timeEntryRepo;
    @Mock FeeNoteRepository feeNoteRepo;
    @Mock AccJournalRepository journalRepo;
    @Mock ClientAccessService clientAccess;
    @InjectMocks AccountantService service;

    TenantId tenant = TenantId.generate();

    @Test void dashboardWithoutFinanceReadsNoFeeNotesOrWip() {
        when(clientRepo.findAllActive(any(), any(Pageable.class))).thenReturn(new PageImpl<AccClient>(List.of()));
        doReturn(List.<AccClient>of()).when(clientAccess).visible(any(), any(), any());   // generic method: when(...).thenReturn(...) would infer List<Object>
        var d = service.getPortfolioDashboard(tenant, false);
        assertTrue(d.financeHidden());
        assertTrue(d.outstandingInvoices().isEmpty());
        assertEquals(0, d.totalOutstandingInvoices().signum());
        verify(feeNoteRepo, never()).findOutstanding(any());
        verify(timeEntryRepo, never()).sumWipByClient(any());
    }

    @Test void dashboardWithFinanceReadsDebtors() {
        when(clientRepo.findAllActive(any(), any(Pageable.class))).thenReturn(new PageImpl<AccClient>(List.of()));
        doReturn(List.<AccClient>of()).when(clientAccess).visible(any(), any(), any());   // generic method: when(...).thenReturn(...) would infer List<Object>
        when(feeNoteRepo.findOutstanding(tenant.getValue())).thenReturn(List.of());
        assertFalse(service.getPortfolioDashboard(tenant, true).financeHidden());
        verify(feeNoteRepo).findOutstanding(tenant.getValue());
    }

    @Test void clientDetailWithoutFinanceLeavesOutFeeNotesAndJournals() {
        UUID client = UUID.randomUUID();
        AccClient c = mock(AccClient.class);
        when(c.getId()).thenReturn(client);
        when(clientRepo.findActiveById(tenant, client)).thenReturn(Optional.of(c));
        when(deadlineRepo.findByClient(client)).thenReturn(List.of());
        when(timeEntryRepo.findByClient(any(), any())).thenReturn(new PageImpl<>(List.of()));
        var d = service.getClientDetail(tenant, client, false);
        assertTrue(d.financeHidden());
        assertTrue(d.recentFeeNotes().isEmpty());
        assertTrue(d.recentJournals().isEmpty());
        verify(feeNoteRepo, never()).findByClient(any(), any());
        verify(journalRepo, never()).findByClient(any(), any());
    }
}
