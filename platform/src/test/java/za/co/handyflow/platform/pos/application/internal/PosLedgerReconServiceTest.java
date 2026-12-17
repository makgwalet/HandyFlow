package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.LedgerReconResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import za.co.handyflow.platform.accounting.application.PostingKeys;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;

/** Which POS takings reached the ledger (OD-16 step 1), through the service. Read-only. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosLedgerReconServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock za.co.handyflow.platform.accounting.application.AccountingFacade accountingFacade;
    @Mock PosSettingsService posSettingsService;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final java.time.LocalDate DAY = java.time.LocalDate.of(2026, 12, 1);

    private PosCashSession closed(String number, String journal) {
        PosCashSession s = PosCashSession.open(tenant, number, UUID.randomUUID(), "Ann", d("0"), null);
        s.close(UUID.randomUUID(), "Ann", d("0"), d("0"), d("0"), 1, null);
        if (journal != null) s.recordJournal(journal, "FAILED".equals(journal) ? "account 1010 is not in the chart of accounts" : null);
        return s;
    }

    private static Object[] row(UUID shift, String tender, long n, String total) { return new Object[]{shift, tender, n, d(total), d("0")}; }

    @Test void groupsTakingsByHowEachShiftsJournalWent() {
        PosCashSession posted = closed("S1", "POSTED"), failed = closed("S2", "FAILED"), never = closed("S3", null);
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.of(
                row(posted.getId(), "CASH", 2, "200.00"), row(failed.getId(), "CARD", 1, "115.00"),
                row(never.getId(), "EFT", 1, "50.00"), row(null, "CARD", 3, "300.00")));
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.<Object[]>of(row(failed.getId(), "CARD", 1, "15.00")));
        when(cashSessionRepo.findAllById(anyIterable())).thenReturn(List.of(posted, failed, never));

        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);

        assertThat(r.buckets()).extracting(LedgerReconResponse.Bucket::code)
                .containsExactly("POSTED", "FAILED", "NEVER_ATTEMPTED", "NO_SHIFT");
        assertThat(r.notInLedgerNet()).isEqualByComparingTo("450.00");   // 100 failed + 50 never + 300 no shift
        assertThat(r.shifts().get(0).bucket()).isNotEqualTo("POSTED");   // problems first
        LedgerReconResponse.Shift f = r.shifts().stream().filter(s -> s.number().equals("S2")).findFirst().orElseThrow();
        assertThat(f.journalError()).contains("chart of accounts");
        assertThat(f.postingKey()).isEqualTo(PostingKeys.of("pos", "session-closed", failed.getId()));
        assertThat(r.timeZone()).isEqualTo("Africa/Johannesburg");
        assertThat(r.notes()).isNotEmpty();
    }

    @Test void aShiftOfAnotherBusinessIsNeverCountedAsPosted() {
        PosCashSession foreign = PosCashSession.open(TenantId.generate(), "X1", UUID.randomUUID(), "Bob", d("0"), null);
        foreign.close(UUID.randomUUID(), "Bob", d("0"), d("0"), d("0"), 1, null);
        foreign.recordJournal("POSTED", null);
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.<Object[]>of(row(foreign.getId(), "CASH", 1, "10.00")));
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.of());
        when(cashSessionRepo.findAllById(anyIterable())).thenReturn(List.of(foreign));

        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);

        assertThat(r.buckets()).singleElement().satisfies(b -> assertThat(b.code()).isEqualTo("NO_SHIFT"));
    }

    @Test void anEmptyPeriodGivesEmptyListsAndStillExplainsItself() {
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.of());
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.of());
        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);
        assertThat(r.buckets()).isEmpty();
        assertThat(r.shiftsCapped()).isFalse();
        assertThat(r.notes()).isNotEmpty();
    }

    @Test void aBadRangeIsRefused() {
        assertThatThrownBy(() -> service.ledgerReconciliation(tenant, DAY, DAY.minusDays(1))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.ledgerReconciliation(tenant, DAY, DAY.plusDays(400))).isInstanceOf(BusinessException.class);
    }

    @Test void aShiftPosFailedButAccountingHoldsShowsAsInTheLedgerWithItsJournalNumber() {
        PosCashSession failed = closed("S9", "FAILED");
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.<Object[]>of(row(failed.getId(), "CASH", 1, "115.00")));
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.of());
        when(cashSessionRepo.findAllById(anyIterable())).thenReturn(List.of(failed));
        when(accountingFacade.findPostedEntry(any(), anyString())).thenReturn(Optional.of(
                new za.co.handyflow.platform.accounting.application.AccountingFacade.PostedEntry(UUID.randomUUID(), "JE-7", DAY, "POSTED", new BigDecimal("115.00"))));

        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);

        assertThat(r.buckets()).singleElement().satisfies(b -> assertThat(b.code()).isEqualTo("POSTED"));
        assertThat(r.shifts().get(0).confirmedEntry()).isEqualTo("JE-7");
        assertThat(r.notInLedgerNet()).isEqualByComparingTo("0");
    }

    @Test void aShiftThatNowTotalsDifferentlyFromItsJournalIsFlaggedAndNotChanged() {
        PosCashSession posted = closed("S10", "POSTED");
        posted.recordPostedAmounts(UUID.randomUUID(), new BigDecimal("115.00"));
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.<Object[]>of(row(posted.getId(), "CASH", 1, "115.00")));
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.of());
        when(cashSessionRepo.findAllById(anyIterable())).thenReturn(List.of(posted));
        when(posSettingsService.ledgerConfig(tenant)).thenReturn(PosSettingsService.LedgerConfig.DEFAULT);
        when(transactionRepo.sumTotalSalesBySession(posted.getId())).thenReturn(new BigDecimal("230.00"));
        when(transactionRepo.sumVatBySession(posted.getId())).thenReturn(new BigDecimal("30.00"));

        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);

        assertThat(r.driftChecked()).isEqualTo(1);
        assertThat(r.shiftsDiffering()).isEqualTo(1);
        LedgerReconResponse.Shift s = r.shifts().get(0);
        assertThat(s.differs()).isTrue();
        assertThat(s.postedTotal()).isEqualByComparingTo("115.00");
        assertThat(s.currentTotal()).isEqualByComparingTo("230.00");
        assertThat(posted.getJournalTotal()).isEqualByComparingTo("115.00");   // nothing was changed
    }

    @Test void aShiftWithNoKeptAmountIsNotComparedAndNotCalledDifferent() {
        PosCashSession old = closed("S11", "POSTED");   // posted before amounts were kept
        when(transactionRepo.reconSales(any(), any(), any())).thenReturn(List.<Object[]>of(row(old.getId(), "CASH", 1, "115.00")));
        when(transactionRepo.reconRefunds(any(), any(), any())).thenReturn(List.of());
        when(cashSessionRepo.findAllById(anyIterable())).thenReturn(List.of(old));

        LedgerReconResponse r = service.ledgerReconciliation(tenant, DAY, DAY);

        assertThat(r.driftChecked()).isZero();
        assertThat(r.shifts().get(0).differs()).isNull();
    }
}
