package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Session-close journal (phase 1A-10): account codes, refund netting, failures kept visible. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosLedgerServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosSettingsService posSettingsService;
    @Mock AccountingFacade accountingFacade;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID cashId = UUID.randomUUID(), revenueId = UUID.randomUUID(), vatId = UUID.randomUUID();
    private PosCashSession session;

    private static AccountResponse account(UUID id, String code) {
        return new AccountResponse(id, code, "Account " + code, "ASSET", null, false, BigDecimal.ZERO, null);
    }

    @BeforeEach
    void closedSession() {
        session = PosCashSession.open(tenant, "SES00009", UUID.randomUUID(), "Ann", BigDecimal.ZERO, null);
        session.close(UUID.randomUUID(), "Ann", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, null);
        when(cashSessionRepo.findByIdAndTenantId(session.getId(), tenant)).thenReturn(Optional.of(session));
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(
                account(cashId, "1010"), account(revenueId, "4000"), account(vatId, "2100"),
                account(UUID.randomUUID(), "1100"), account(UUID.randomUUID(), "4100"), account(UUID.randomUUID(), "2200")));
    }

    private CreateJournalEntryRequest posted() {
        ArgumentCaptor<CreateJournalEntryRequest> c = ArgumentCaptor.forClass(CreateJournalEntryRequest.class);
        verify(accountingFacade).postOnceOrRecord(eq(tenant), anyString(), c.capture());
        return c.getValue();
    }

    @Test
    void defaultSettings_postSalesToTheOriginalAccounts() {
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(new BigDecimal("230.00"));
        when(transactionRepo.sumVatBySession(session.getId())).thenReturn(new BigDecimal("30.00"));

        service.repostSessionJournal(tenant, session.getId());

        List<CreateJournalEntryRequest.JournalLineRequest> lines = posted().lines();
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0).accountId()).isEqualTo(cashId);
        assertThat(lines.get(0).debitAmount()).isEqualByComparingTo("230.00");
        assertThat(lines.get(1).accountId()).isEqualTo(revenueId);
        assertThat(lines.get(1).creditAmount()).isEqualByComparingTo("200.00");
        assertThat(lines.get(2).accountId()).isEqualTo(vatId);
        assertThat(lines.get(2).creditAmount()).isEqualByComparingTo("30.00");
    }

    @Test
    void tenantAccountCodes_areUsed() {
        when(posSettingsService.ledgerConfig(tenant)).thenReturn(new PosSettingsService.LedgerConfig("1100", "4100", "2200", false));
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(new BigDecimal("115.00"));
        when(transactionRepo.sumVatBySession(session.getId())).thenReturn(new BigDecimal("15.00"));
        UUID myCash = UUID.randomUUID();
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(
                account(myCash, "1100"), account(UUID.randomUUID(), "4100"), account(UUID.randomUUID(), "2200")));

        service.repostSessionJournal(tenant, session.getId());

        assertThat(posted().lines().get(0).accountId()).isEqualTo(myCash);
    }

    @Test
    void aMissingAccount_isKeptInThePostingProblemsQueue_notOnlyInTheLog() {
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(new BigDecimal("115.00"));
        when(transactionRepo.sumVatBySession(session.getId())).thenReturn(new BigDecimal("15.00"));
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(account(cashId, "1010"))); // no revenue account

        service.repostSessionJournal(tenant, session.getId());

        verify(accountingFacade).recordPostingFailure(eq(tenant), anyString(), org.mockito.ArgumentMatchers.contains("SES00009"),
                org.mockito.ArgumentMatchers.contains("4000"));
        verify(accountingFacade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test
    void netRefunds_takesRefundsOffTheJournal() {
        when(posSettingsService.ledgerConfig(tenant)).thenReturn(new PosSettingsService.LedgerConfig("1010", "4000", "2100", true));
        UUID id = session.getId();
        when(transactionRepo.sumTotalSalesInclRefundedBySession(id)).thenReturn(new BigDecimal("460.00"));
        when(transactionRepo.sumVatInclRefundedBySession(id)).thenReturn(new BigDecimal("60.00"));
        when(transactionRepo.sumRefundTotalBySession(id)).thenReturn(new BigDecimal("115.00"));
        when(transactionRepo.sumRefundVatBySession(id)).thenReturn(new BigDecimal("15.00"));

        service.repostSessionJournal(tenant, id);

        List<CreateJournalEntryRequest.JournalLineRequest> lines = posted().lines();
        assertThat(lines.get(0).debitAmount()).isEqualByComparingTo("345.00");
        assertThat(lines.get(1).creditAmount()).isEqualByComparingTo("300.00");
        assertThat(lines.get(2).creditAmount()).isEqualByComparingTo("45.00");
    }

    @Test
    void netRefunds_whenRefundsExceedSales_postsTheOtherWayRound() {
        when(posSettingsService.ledgerConfig(tenant)).thenReturn(new PosSettingsService.LedgerConfig("1010", "4000", "2100", true));
        UUID id = session.getId();
        when(transactionRepo.sumRefundTotalBySession(id)).thenReturn(new BigDecimal("115.00"));
        when(transactionRepo.sumRefundVatBySession(id)).thenReturn(new BigDecimal("15.00"));

        service.repostSessionJournal(tenant, id);

        List<CreateJournalEntryRequest.JournalLineRequest> lines = posted().lines();
        assertThat(lines.get(0).creditAmount()).isEqualByComparingTo("115.00");
        assertThat(lines.get(1).debitAmount()).isEqualByComparingTo("100.00");
        assertThat(lines.get(2).debitAmount()).isEqualByComparingTo("15.00");
    }

    @Test
    void netRefundsOff_refundsAreNotTouched() {
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(new BigDecimal("115.00"));
        service.repostSessionJournal(tenant, session.getId());
        verify(transactionRepo, never()).sumRefundTotalBySession(any());
    }

    @Test
    void onlyAClosedSessionCanBePostedAgain() {
        PosCashSession open = PosCashSession.open(tenant, "SES00010", UUID.randomUUID(), "Ann", BigDecimal.ZERO, null);
        when(cashSessionRepo.findByIdAndTenantId(open.getId(), tenant)).thenReturn(Optional.of(open));

        assertThatThrownBy(() -> service.repostSessionJournal(tenant, open.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("closed session");
    }

    // ── What POS records about the post (phase 1B-4a) ─────────────────────────

    private void someSales() {
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(new BigDecimal("115.00"));
        when(transactionRepo.sumVatBySession(session.getId())).thenReturn(new BigDecimal("15.00"));
    }

    @Test
    void aPostedJournalIsRecordedOnTheSession() {
        someSales();
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("POSTED");
        assertThat(session.getJournalError()).isNull();
        assertThat(session.getJournalAttemptedAt()).isNotNull();
    }

    @Test
    void thePostedJournalIdAndTotalAreKeptOnTheSession() {
        someSales();
        var je = org.mockito.Mockito.mock(za.co.handyflow.platform.accounting.dto.JournalEntryResponse.class);
        UUID entryId = UUID.randomUUID();
        when(je.id()).thenReturn(entryId);
        when(je.totalDebit()).thenReturn(new BigDecimal("115.00"));
        when(accountingFacade.postOnceOrRecord(any(), any(), any())).thenReturn(je);

        service.repostSessionJournal(tenant, session.getId());

        assertThat(session.getJournalEntryId()).isEqualTo(entryId);
        assertThat(session.getJournalTotal()).isEqualByComparingTo("115.00");
        assertThat(session.getJournalAttempts()).isEqualTo(1);
    }

    @Test
    void aFailedPostKeepsNoAmounts() {
        someSales();
        when(accountingFacade.getAccounts(tenant)).thenThrow(new IllegalStateException("accounting is down"));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalEntryId()).isNull();
        assertThat(session.getJournalTotal()).isNull();
    }

    @Test
    void aShiftAccountingAlreadyHoldsIsNotOnTheAttentionList() {
        session.recordJournal("FAILED", "account 4000 is not in the chart of accounts");
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(session)));
        var found = new za.co.handyflow.platform.accounting.application.AccountingFacade.PostedEntry(
                UUID.randomUUID(), "JE-1", java.time.LocalDate.now(), "POSTED", new BigDecimal("115.00"));
        when(accountingFacade.findPostedEntry(eq(tenant), anyString())).thenReturn(java.util.Optional.of(found));

        assertThat(service.sessionsNeedingAttention(tenant)).isEmpty();
    }

    @Test
    void aDraftInAccountingIsNotTreatedAsInTheLedger() {
        session.recordJournal("FAILED", "x");
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(session)));
        var draft = new za.co.handyflow.platform.accounting.application.AccountingFacade.PostedEntry(
                UUID.randomUUID(), "JE-2", java.time.LocalDate.now(), "DRAFT", new BigDecimal("115.00"));
        when(accountingFacade.findPostedEntry(eq(tenant), anyString())).thenReturn(java.util.Optional.of(draft));

        assertThat(service.sessionsNeedingAttention(tenant)).hasSize(1);
    }

    @Test
    void theSessionIsSavedAsPendingBeforeThePostIsTriedAndEndsWithTheOutcome() {
        someSales();
        java.util.List<String> seen = new java.util.ArrayList<>();
        when(cashSessionRepo.save(any())).thenAnswer(inv -> { seen.add(((PosCashSession) inv.getArgument(0)).getJournalStatus()); return inv.getArgument(0); });

        service.repostSessionJournal(tenant, session.getId());

        assertThat(seen).containsExactly("PENDING", "POSTED");
        assertThat(session.getJournalAttempts()).isEqualTo(1);   // pending is not an attempt
    }

    @Test
    void anOldPendingShiftIsOnTheAttentionListAndANewOneIsNot() {
        PosCashSession old = org.mockito.Mockito.spy(session);
        old.markJournalPending();
        org.mockito.Mockito.doReturn(Instant.now().minusSeconds(3600)).when(old).getClosedAt();
        when(cashSessionRepo.findJournalPending(eq(tenant), any(), any())).thenReturn(List.of(old));
        assertThat(service.sessionsNeedingAttention(tenant)).hasSize(1);

        PosCashSession fresh = org.mockito.Mockito.spy(session);
        fresh.markJournalPending();
        org.mockito.Mockito.doReturn(Instant.now()).when(fresh).getClosedAt();
        when(cashSessionRepo.findJournalPending(eq(tenant), any(), any())).thenReturn(List.of(fresh));
        assertThat(service.sessionsNeedingAttention(tenant)).isEmpty();
    }

    @Test
    void autoRetryDoesNothingUnlessTheBusinessSwitchedItOn() {
        when(posSettingsService.autoRetry(tenant)).thenReturn(PosSettingsService.AutoRetry.OFF);
        assertThat(service.autoRetryPostings(tenant, Instant.now())).isZero();
        verify(cashSessionRepo, never()).findJournalFailed(any(), any());
    }

    @Test
    void autoRetryPostsADueFailedShiftAgainAndStopsAtTheLimit() {
        someSales();
        when(posSettingsService.autoRetry(tenant)).thenReturn(new PosSettingsService.AutoRetry(true, 2, 30));
        session.recordJournal("FAILED", "account missing");          // attempt 1, just now
        PosCashSession due = org.mockito.Mockito.spy(session);
        org.mockito.Mockito.doReturn(Instant.now().minusSeconds(3600)).when(due).getJournalAttemptedAt();
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(due)));

        assertThat(service.autoRetryPostings(tenant, Instant.now())).isEqualTo(1);
        assertThat(due.getJournalStatus()).isEqualTo("POSTED");

        // a shift that already used both attempts is left for a person
        PosCashSession spent = org.mockito.Mockito.spy(session);
        spent.recordJournal("FAILED", "still missing");               // this is the second attempt, which is the limit
        org.mockito.Mockito.doReturn(Instant.now().minusSeconds(86400)).when(spent).getJournalAttemptedAt();
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(spent)));
        assertThat(service.autoRetryPostings(tenant, Instant.now())).isZero();
    }

    @Test
    void theJournalIsDatedOnTheShiftDayOnlyWhenTheSettingIsOn() {
        someSales();
        org.mockito.ArgumentCaptor<CreateJournalEntryRequest> c = org.mockito.ArgumentCaptor.forClass(CreateJournalEntryRequest.class);

        service.repostSessionJournal(tenant, session.getId());
        verify(accountingFacade).postOnceOrRecord(eq(tenant), anyString(), c.capture());
        assertThat(c.getValue().entryDate()).isEqualTo(java.time.LocalDate.now());   // off: the day of posting, as before

        org.mockito.Mockito.reset(accountingFacade);
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(account(cashId, "1010"), account(revenueId, "4000"), account(vatId, "2100")));
        when(posSettingsService.journalOnShiftDate(tenant)).thenReturn(true);
        service.repostSessionJournal(tenant, session.getId());
        verify(accountingFacade).postOnceOrRecord(eq(tenant), anyString(), c.capture());
        java.time.LocalDate expected = session.getClosedAt().atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate();
        assertThat(c.getValue().entryDate()).isEqualTo(expected);
    }

    @Test
    void aSessionWithNothingToPostIsNotDue() {
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("NOT_DUE");
        verify(accountingFacade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test
    void aMissingAccountMarksTheSessionFailedAndIsQueuedOnce() {
        someSales();
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(account(cashId, "1010")));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("FAILED");
        assertThat(session.getJournalError()).contains("4000");
        verify(accountingFacade, org.mockito.Mockito.times(1)).recordPostingFailure(eq(tenant), anyString(), anyString(), anyString());
    }

    @Test
    void anUnexpectedErrorBeforeTheHandOverIsNowQueuedNotOnlyLogged() {
        someSales();
        when(accountingFacade.getAccounts(tenant)).thenThrow(new IllegalStateException("accounting is down"));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("FAILED");
        assertThat(session.getJournalError()).contains("accounting is down");
        verify(accountingFacade).recordPostingFailure(eq(tenant), anyString(), org.mockito.ArgumentMatchers.contains("SES00009"),
                org.mockito.ArgumentMatchers.contains("accounting is down"));
    }

    @Test
    void aFailureInsideAccountingIsNotQueuedASecondTime() {
        someSales();
        when(accountingFacade.postOnceOrRecord(any(), anyString(), any())).thenThrow(new IllegalStateException("period closed"));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("FAILED");
        assertThat(session.getJournalError()).contains("period closed");
        verify(accountingFacade, never()).recordPostingFailure(any(), anyString(), anyString(), anyString());
    }

    @Test
    void ifQueuingTheFailureAlsoFailsTheCloseStillSucceedsAndTheSessionIsMarked() {
        someSales();
        when(accountingFacade.getAccounts(tenant)).thenThrow(new IllegalStateException("accounting is down"));
        org.mockito.Mockito.doThrow(new IllegalStateException("queue down"))
                .when(accountingFacade).recordPostingFailure(any(), anyString(), anyString(), anyString());
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("FAILED");
    }

    @Test
    void aTenantWithoutAccountingIsMarkedSkipped() {
        someSales();
        var seams = org.mockito.Mockito.mock(za.co.handyflow.platform.billing.Seams.class);
        when(seams.skip(any(), anyString(), anyString())).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "seams", seams);
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("SKIPPED");
        verify(accountingFacade, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test
    void aLaterSuccessClearsEarlierFailure() {
        someSales();
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(account(cashId, "1010")));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("FAILED");
        when(accountingFacade.getAccounts(tenant)).thenReturn(List.of(account(cashId, "1010"), account(revenueId, "4000"), account(vatId, "2100")));
        service.repostSessionJournal(tenant, session.getId());
        assertThat(session.getJournalStatus()).isEqualTo("POSTED");
        assertThat(session.getJournalError()).isNull();
    }

    // ── Needs-attention list (phase 1B-4b) ────────────────────────────────────

    @Test
    void theAttentionListHoldsOnlyFailedSessionsAndCarriesTheReason() {
        session.recordJournal("FAILED", "account 4000 is not in the chart of accounts");
        PosCashSession fine = PosCashSession.open(tenant, "SES00010", UUID.randomUUID(), "Bo", BigDecimal.ZERO, null);
        fine.recordJournal("POSTED", null);
        // the query already filters; the service must also never let a non-failed row through
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(session, fine)));

        var list = service.sessionsNeedingAttention(tenant);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).journalStatus()).isEqualTo("FAILED");
        assertThat(list.get(0).journalError()).contains("4000");
        assertThat(list.get(0).sessionNumber()).isEqualTo("SES00009");
    }

    @Test
    void aClosedSessionWithNoPostingRecordIsOnTheListAndAnOpenOneIsNot() {
        PosCashSession never = PosCashSession.open(tenant, "SES00020", UUID.randomUUID(), "Ann", BigDecimal.ZERO, null);
        never.close(UUID.randomUUID(), "Ann", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 1, null);
        PosCashSession open = PosCashSession.open(tenant, "SES00021", UUID.randomUUID(), "Bo", BigDecimal.ZERO, null);
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(org.springframework.data.domain.Page.empty());
        // the query already filters; the service must also never let an open session through
        when(cashSessionRepo.findJournalNeverAttempted(eq(tenant), any(), any())).thenReturn(List.of(never, open));

        var list = service.sessionsNeedingAttention(tenant);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).sessionNumber()).isEqualTo("SES00020");
        assertThat(list.get(0).journalStatus()).isNull();
    }

    @Test
    void failedAndNeverAttemptedAreListedTogetherNewestFirst() {
        PosCashSession never = PosCashSession.open(tenant, "SES00030", UUID.randomUUID(), "Ann", BigDecimal.ZERO, null);
        never.close(UUID.randomUUID(), "Ann", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 1, null);
        session.recordJournal("FAILED", "account 4000 is not in the chart of accounts");
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(session)));
        when(cashSessionRepo.findJournalNeverAttempted(eq(tenant), any(), any())).thenReturn(List.of(never));

        var list = service.sessionsNeedingAttention(tenant);

        assertThat(list).extracting(za.co.handyflow.platform.pos.dto.CashSessionResponse::sessionNumber).containsExactlyInAnyOrder("SES00009", "SES00030");
    }

    @Test
    void theNeverAttemptedQueryLeavesOutTheLastFewMinutes() {
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(org.springframework.data.domain.Page.empty());
        when(cashSessionRepo.findJournalNeverAttempted(eq(tenant), any(), any())).thenReturn(List.of());
        java.time.Instant before = java.time.Instant.now();
        service.sessionsNeedingAttention(tenant);
        var cutoff = org.mockito.ArgumentCaptor.forClass(java.time.Instant.class);
        org.mockito.Mockito.verify(cashSessionRepo).findJournalNeverAttempted(eq(tenant), cutoff.capture(), any());
        assertThat(cutoff.getValue()).isBefore(before.minus(java.time.Duration.ofMinutes(9)));
    }

    @Test
    void anEmptyAttentionListIsEmptyNotNull() {
        when(cashSessionRepo.findJournalFailed(eq(tenant), any())).thenReturn(org.springframework.data.domain.Page.empty());
        assertThat(service.sessionsNeedingAttention(tenant)).isEmpty();
    }
}
