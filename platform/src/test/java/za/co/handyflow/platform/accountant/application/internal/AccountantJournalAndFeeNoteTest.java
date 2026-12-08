package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.accountant.domain.model.*;
import za.co.handyflow.platform.accountant.domain.repository.*;
import za.co.handyflow.platform.accountant.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Journal controls (balance, locked month, signed-off year, preparer cannot post) and fee note maths and postings. */
@ExtendWith(MockitoExtension.class)
class AccountantJournalAndFeeNoteTest {
    @Mock AccClientRepository clientRepo;
    @Mock AccJournalRepository journalRepo;
    @Mock AccPeriodRepository periodRepo;
    @Mock AccCoaAccountRepository coaAccountRepo;
    @Mock ClientAccessService clientAccess;
    @Mock EngagementService engagements;
    @Mock FeeNoteRepository feeNoteRepo;
    @Mock TimeEntryRepository timeEntryRepo;
    @Mock FeeNoteNumberGenerator feeNoteNumberGen;
    @Mock AccPaymentReceivedRepository paymentRepo;
    @Mock AccountantPostingService posting;
    @Spy VatRateProvider vatRateProvider = new VatRateProvider(new BigDecimal("15.00"));
    @InjectMocks AccountantService service;

    TenantId tenant = TenantId.generate();
    UUID client = UUID.randomUUID(), preparer = UUID.randomUUID(), other = UUID.randomUUID();
    UUID debitAccount = UUID.randomUUID(), creditAccount = UUID.randomUUID();

    @BeforeEach void clientExists() {
        lenient().when(clientRepo.findActiveById(tenant, client)).thenReturn(Optional.of(mock(AccClient.class)));
        lenient().when(paymentRepo.sumByFeeNoteId(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(coaAccountRepo.findActiveByClient(client)).thenReturn(List.of(account(debitAccount), account(creditAccount)));
    }

    private AccCoaAccount account(UUID id) {
        AccCoaAccount a = mock(AccCoaAccount.class);
        lenient().when(a.getId()).thenReturn(id);
        lenient().when(a.getTenantId()).thenReturn(tenant.getValue());
        return a;
    }

    @Test void accountOfAnotherClientIsRefused() {
        var req = new CreateJournalRequest(2026, 11, "JNL-2", "Bad", "STANDARD", LocalDate.of(2026, 11, 30), List.of(
                new JournalLineRequest(other, "Dr", new BigDecimal("10"), null, null, null),
                new JournalLineRequest(creditAccount, "Cr", null, new BigDecimal("10"), null, null)));
        var ex = assertThrows(HandyFlowException.class, () -> service.createJournal(tenant, client, req, preparer));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(journalRepo, never()).save(any());
    }

    private CreateJournalRequest journal(String debit, String credit) {
        return new CreateJournalRequest(2026, 11, "JNL-1", "Accrue audit fee", "STANDARD", LocalDate.of(2026, 11, 30), List.of(
                new JournalLineRequest(debitAccount, "Dr", new BigDecimal(debit), null, null, null),
                new JournalLineRequest(creditAccount, "Cr", null, new BigDecimal(credit), null, null)));
    }

    private void periodIs(AccPeriod p) {
        when(periodRepo.findByClientAndYearMonth(client, 2026, 11)).thenReturn(Optional.of(p));
    }

    // ── journals ──

    @Test void unbalancedJournalIsRefusedAndNothingIsSaved() {
        var ex = assertThrows(HandyFlowException.class, () -> service.createJournal(tenant, client, journal("100", "90"), preparer));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(journalRepo, never()).save(any());
    }

    @Test void lockedMonthIsRefused() {
        AccPeriod locked = mock(AccPeriod.class);
        when(locked.getStatus()).thenReturn("LOCKED");
        periodIs(locked);
        assertThrows(HandyFlowException.class, () -> service.createJournal(tenant, client, journal("100", "100"), preparer));
        verify(journalRepo, never()).save(any());
    }

    @Test void signedOffYearIsRefused() {
        doThrow(new HandyFlowException("Year signed off", HttpStatus.CONFLICT, "SIGNED_OFF"))
                .when(engagements).requireNotSignedOff(tenant, client, 2026, 11);
        assertThrows(HandyFlowException.class, () -> service.createJournal(tenant, client, journal("100", "100"), preparer));
        verifyNoInteractions(journalRepo);
    }

    @Test void clientOutsideTheCallersAccessIsRefused() {
        doThrow(new HandyFlowException("No access", HttpStatus.FORBIDDEN, "NO_CLIENT_ACCESS")).when(clientAccess).require(tenant, client);
        assertThrows(HandyFlowException.class, () -> service.createJournal(tenant, client, journal("100", "100"), preparer));
        verifyNoInteractions(journalRepo);
    }

    @Test void balancedJournalIsSavedAsPreparedByTheCaller() {
        periodIs(AccPeriod.create(tenant.getValue(), client, 2026, 11));
        var out = service.createJournal(tenant, client, journal("100", "100"), preparer);
        assertEquals("PREPARED", out.status());
        assertTrue(out.balanced());
        verify(journalRepo).save(any(AccJournal.class));
    }

    private AccJournal reviewedJournal(UUID preparedBy) {
        AccJournal j = AccJournal.create(tenant.getValue(), client, UUID.randomUUID(), "JNL-2", "Test", "GENERAL", LocalDate.of(2026, 11, 30), preparedBy);
        j.getLines().add(AccJournalLine.debit(tenant.getValue(), j.getId(), debitAccount, new BigDecimal("50"), "Dr", 0));
        j.getLines().add(AccJournalLine.credit(tenant.getValue(), j.getId(), creditAccount, new BigDecimal("50"), "Cr", 1));
        j.submitForReview(other);
        when(journalRepo.findByTenantIdAndId(tenant.getValue(), j.getId())).thenReturn(Optional.of(j));
        return j;
    }

    @Test void thePersonWhoPreparedAJournalCannotPostIt() {
        AccJournal j = reviewedJournal(preparer);
        var ex = assertThrows(HandyFlowException.class, () -> service.postJournal(tenant, client, j.getId(), preparer));
        assertEquals("SAME_PERSON", ex.getErrorCode());
        verify(journalRepo, never()).save(any());
    }

    @Test void anotherPersonCanPostIt() {
        AccJournal j = reviewedJournal(preparer);
        var out = service.postJournal(tenant, client, j.getId(), other);
        assertEquals("POSTED", out.status());
        verify(journalRepo).save(j);
    }

    @Test void aJournalOfAnotherClientIsNotFound() {
        AccJournal j = reviewedJournal(preparer);
        assertThrows(ResourceNotFoundException.class, () -> service.postJournal(tenant, UUID.randomUUID(), j.getId(), other));
        verify(journalRepo, never()).save(any());
    }

    // ── fee notes ──

    private CreateFeeNoteRequest feeNote(List<UUID> entries, String fixedFee, boolean vat) {
        return new CreateFeeNoteRequest(client, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), entries,
                fixedFee == null ? null : new BigDecimal(fixedFee), vat, null);
    }

    @Test void fixedFeeWithVatAddsFifteenPercentAndPostsTheRevenue() {
        when(feeNoteNumberGen.next(eq(tenant), any(java.time.LocalDate.class))).thenReturn("FN-0001");
        when(timeEntryRepo.findUnbilledByClient(tenant.getValue(), client)).thenReturn(List.of());
        var out = service.generateFeeNote(tenant, feeNote(List.of(), "1000.00", true));
        assertEquals(new BigDecimal("1000.00"), out.subtotal());
        assertEquals(new BigDecimal("150.00"), out.vatAmount());
        assertEquals(new BigDecimal("1150.00"), out.total());
        verify(posting).postFeeNoteRevenue(eq(tenant), any(FeeNote.class), eq(new BigDecimal("1000.00")), eq(new BigDecimal("150.00")));
        verify(feeNoteRepo).save(any(FeeNote.class));
    }

    @Test void fixedFeeWithoutVatHasNoVat() {
        when(feeNoteNumberGen.next(eq(tenant), any(java.time.LocalDate.class))).thenReturn("FN-0002");
        when(timeEntryRepo.findUnbilledByClient(tenant.getValue(), client)).thenReturn(List.of());
        var out = service.generateFeeNote(tenant, feeNote(List.of(), "1000.00", false));
        assertEquals(0, out.vatAmount().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("1000.00"), out.total());
    }

    @Test void billedTimeEntriesAreMarkedBilledAndTotalled() {
        TimeEntry e = TimeEntry.create(tenant.getValue(), client, preparer, "Thandi", LocalDate.of(2026, 11, 20), "TAX", "Return", new BigDecimal("2"), new BigDecimal("500"), true);
        when(feeNoteNumberGen.next(eq(tenant), any(java.time.LocalDate.class))).thenReturn("FN-0003");
        when(timeEntryRepo.findUnbilledByClient(tenant.getValue(), client)).thenReturn(List.of(e));
        var out = service.generateFeeNote(tenant, feeNote(List.of(), null, false));
        assertEquals(new BigDecimal("1000.00"), out.subtotal());
        assertEquals("BILLED", e.getStatus());
        verify(timeEntryRepo).save(e);
    }

    @Test void aMissingTimeEntryStopsTheFeeNote() {
        UUID missing = UUID.randomUUID();
        when(timeEntryRepo.findByTenantIdAndId(tenant.getValue(), missing)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.generateFeeNote(tenant, feeNote(List.of(missing), null, true)));
        verify(feeNoteRepo, never()).save(any());
        verifyNoInteractions(posting);
    }

    @Test void aTimeEntryOfAnotherClientIsRefused() {
        TimeEntry other = TimeEntry.create(tenant.getValue(), UUID.randomUUID(), preparer, "Thandi", LocalDate.of(2026, 11, 20), "TAX", "Return", new BigDecimal("2"), new BigDecimal("500"), true);
        when(timeEntryRepo.findByTenantIdAndId(tenant.getValue(), other.getId())).thenReturn(Optional.of(other));
        var ex = assertThrows(HandyFlowException.class, () -> service.generateFeeNote(tenant, feeNote(List.of(other.getId()), null, true)));
        assertEquals("TIME_ENTRY_OTHER_CLIENT", ex.getErrorCode());
        assertEquals("UNBILLED", other.getStatus());
        verify(feeNoteRepo, never()).save(any());
        verifyNoInteractions(posting);
    }

    @Test void aTimeEntryAlreadyBilledIsRefused() {
        TimeEntry done = TimeEntry.create(tenant.getValue(), client, preparer, "Thandi", LocalDate.of(2026, 11, 20), "TAX", "Return", new BigDecimal("2"), new BigDecimal("500"), true);
        done.markBilled(UUID.randomUUID());
        when(timeEntryRepo.findByTenantIdAndId(tenant.getValue(), done.getId())).thenReturn(Optional.of(done));
        var ex = assertThrows(HandyFlowException.class, () -> service.generateFeeNote(tenant, feeNote(List.of(done.getId()), null, true)));
        assertEquals("TIME_ENTRY_NOT_UNBILLED", ex.getErrorCode());
        verify(feeNoteRepo, never()).save(any());
    }

    @Test void unbilledTimeIsReadForThisCompanyOnly() {
        when(timeEntryRepo.findUnbilledByClient(tenant.getValue(), client)).thenReturn(List.of());
        service.getUnbilledTime(tenant, client);
        verify(timeEntryRepo).findUnbilledByClient(tenant.getValue(), client);
        verify(timeEntryRepo, never()).findById(any());
    }

    @Test void clientOutsideTheCallersAccessCannotBeBilled() {
        doThrow(new HandyFlowException("No access", HttpStatus.FORBIDDEN, "NO_CLIENT_ACCESS")).when(clientAccess).require(tenant, client);
        assertThrows(HandyFlowException.class, () -> service.generateFeeNote(tenant, feeNote(List.of(), "100", true)));
        verify(feeNoteRepo, never()).save(any());
        verifyNoInteractions(posting);
    }
}
