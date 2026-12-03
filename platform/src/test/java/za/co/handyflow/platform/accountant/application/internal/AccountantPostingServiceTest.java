package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.accountant.domain.model.FeeNote;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A fee note or payment that cannot be posted ends up in the posting-problems queue, never only in a log. */
class AccountantPostingServiceTest {
    AccountingFacade facade = mock(AccountingFacade.class);
    AccountantPostingService service = new AccountantPostingService(facade);
    TenantId tenant = TenantId.of(UUID.randomUUID());
    UUID ar = UUID.randomUUID(), revenue = UUID.randomUUID(), vat = UUID.randomUUID(), bank = UUID.randomUUID();
    FeeNote note = FeeNote.create(tenant.getValue(), UUID.randomUUID(), "FN-0001", LocalDate.now(), LocalDate.now().plusDays(30),
            new BigDecimal("1000.00"), new BigDecimal("150.00"));

    AccountResponse account(UUID id, String code) {
        return new AccountResponse(id, code, "Account " + code, "ASSET", null, false, BigDecimal.ZERO, null);
    }

    void chart(boolean withAr, boolean withRevenue, boolean withVat) {
        List<AccountResponse> list = new java.util.ArrayList<>();
        if (withAr) list.add(account(ar, "1100"));
        if (withRevenue) list.add(account(revenue, "4000"));
        if (withVat) list.add(account(vat, "2100"));
        when(facade.getAccounts(tenant)).thenReturn(list);
    }

    @Test void feeNotePostsOnceWithTheFeeNoteKey() {
        chart(true, true, true);
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), new BigDecimal("150.00"));
        ArgumentCaptor<CreateJournalEntryRequest> c = ArgumentCaptor.forClass(CreateJournalEntryRequest.class);
        verify(facade).postOnceOrRecord(eq(tenant), eq(AccountantPostingService.feeNoteKey(note.getId())), c.capture());
        assertEquals(3, c.getValue().lines().size());
        verify(facade, never()).recordPostingFailure(any(), any(), any(), any());
    }

    @Test void feeNoteWithNoVatPostsTwoLines() {
        chart(true, true, false);
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), BigDecimal.ZERO);
        ArgumentCaptor<CreateJournalEntryRequest> c = ArgumentCaptor.forClass(CreateJournalEntryRequest.class);
        verify(facade).postOnceOrRecord(eq(tenant), anyString(), c.capture());
        assertEquals(2, c.getValue().lines().size());
    }

    @Test void missingReceivablesAccountIsQueuedNotJustLogged() {
        chart(false, true, true);
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), new BigDecimal("150.00"));
        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(facade).recordPostingFailure(eq(tenant), eq(AccountantPostingService.feeNoteKey(note.getId())), anyString(), reason.capture());
        assertTrue(reason.getValue().contains("1100"));
        assertTrue(reason.getValue().contains("FN-0001"));
        verify(facade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test void missingRevenueOrVatAccountIsQueued() {
        chart(true, false, true);
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), new BigDecimal("150.00"));
        chart(true, true, false);
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), new BigDecimal("150.00"));
        verify(facade, times(2)).recordPostingFailure(eq(tenant), anyString(), anyString(), anyString());
        verify(facade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test void anUnexpectedErrorIsQueuedWithoutReplacingAnAlreadyQueuedFailure() {
        when(facade.getAccounts(tenant)).thenThrow(new IllegalStateException("db down"));
        service.postFeeNoteRevenue(tenant, note, new BigDecimal("1000.00"), new BigDecimal("150.00"));
        verify(facade).recordUnexpectedPostingFailure(eq(tenant), eq(AccountantPostingService.feeNoteKey(note.getId())), anyString(), any(Throwable.class));
        verify(facade, never()).recordPostingFailure(any(), any(), any(), any());
    }

    @Test void paymentPostsBankToReceivablesWithThePaymentKey() {
        chart(true, true, true);
        UUID paymentId = UUID.randomUUID(), bankAccount = UUID.randomUUID();
        when(facade.resolveBankAccountGL(tenant, bankAccount)).thenReturn(Optional.of(bank));
        service.postPayment(tenant, note, paymentId, new BigDecimal("500.00"), bankAccount);
        ArgumentCaptor<CreateJournalEntryRequest> c = ArgumentCaptor.forClass(CreateJournalEntryRequest.class);
        verify(facade).postOnceOrRecord(eq(tenant), eq(AccountantPostingService.paymentKey(paymentId)), c.capture());
        assertEquals(bank, c.getValue().lines().get(0).accountId());
        assertEquals(ar, c.getValue().lines().get(1).accountId());
    }

    @Test void twoPaymentsHaveTwoKeysAndTheSamePaymentHasOne() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertNotEquals(AccountantPostingService.paymentKey(a), AccountantPostingService.paymentKey(b));
        assertEquals(AccountantPostingService.paymentKey(a), AccountantPostingService.paymentKey(a));
    }

    @Test void paymentWithNoBankAccountOrAnUnlinkedOneIsQueued() {
        chart(true, true, true);
        UUID paymentId = UUID.randomUUID();
        service.postPayment(tenant, note, paymentId, new BigDecimal("500.00"), null);
        UUID unlinked = UUID.randomUUID();
        when(facade.resolveBankAccountGL(tenant, unlinked)).thenReturn(Optional.empty());
        service.postPayment(tenant, note, paymentId, new BigDecimal("500.00"), unlinked);
        verify(facade, times(2)).recordPostingFailure(eq(tenant), eq(AccountantPostingService.paymentKey(paymentId)), anyString(), anyString());
        verify(facade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test void paymentWithNoReceivablesAccountIsQueued() {
        chart(false, true, true);
        UUID bankAccount = UUID.randomUUID();
        when(facade.resolveBankAccountGL(tenant, bankAccount)).thenReturn(Optional.of(bank));
        service.postPayment(tenant, note, UUID.randomUUID(), new BigDecimal("500.00"), bankAccount);
        verify(facade).recordPostingFailure(eq(tenant), anyString(), anyString(), contains("1100"));
    }
}
