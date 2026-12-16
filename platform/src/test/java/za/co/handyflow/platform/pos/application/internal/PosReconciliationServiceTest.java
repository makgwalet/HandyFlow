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
import za.co.handyflow.platform.pos.dto.ReconciliationResponse;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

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

/** The reconciliation view of one session (phase 2F): read-only, and honest about what changed or does not add up. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosReconciliationServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosPaymentRepository paymentRepo;
    @Mock PosSettingsService posSettingsService;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private PosCashSession session;

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @BeforeEach
    void closedSession() {
        session = PosCashSession.open(tenant, "SES00009", UUID.randomUUID(), "Ann", d("200.00"), null);
        session.close(UUID.randomUUID(), "Ann", d("480.50"), d("500.00"), d("1000.00"), 8, null);
        when(cashSessionRepo.findByIdAndTenantId(session.getId(), tenant)).thenReturn(Optional.of(session));
        when(transactionRepo.sumCashSalesBySession(session.getId())).thenReturn(d("500.00"));
        when(transactionRepo.sumTotalSalesInclRefundedBySession(session.getId())).thenReturn(d("1000.00"));
        when(transactionRepo.sumRefundTotalBySession(session.getId())).thenReturn(d("115.00"));
    }

    @Test
    void layoutOfACashUpWithADifference() {
        ReconciliationResponse r = service.reconciliation(tenant, session.getId());

        assertThat(r.expectedCash()).isEqualByComparingTo("500.00");
        assertThat(r.countedCash()).isEqualByComparingTo("480.50");
        assertThat(r.cashVariance()).isEqualByComparingTo("-19.50");
        assertThat(r.netTotal()).isEqualByComparingTo("885.00");
        assertThat(r.changedSinceClose()).isFalse();
        assertThat(r.findings()).hasSize(1);
        assertThat(r.findings().get(0)).contains("R480.50").contains("R500.00");
        assertThat(r.paymentRecordsKept()).isFalse();
    }

    @Test
    void aSaleChangedAfterCashUpIsFlaggedBecauseExpectedCashMoved() {
        when(transactionRepo.sumCashSalesBySession(session.getId())).thenReturn(d("485.00"));
        ReconciliationResponse r = service.reconciliation(tenant, session.getId());
        assertThat(r.changedSinceClose()).isTrue();
        assertThat(r.expectedCash()).isEqualByComparingTo("500.00");      // what was stored at cash-up is not rewritten
        assertThat(r.expectedCashNow()).isEqualByComparingTo("485.00");
        assertThat(r.findings()).anyMatch(s -> s.contains("has changed since"));
    }

    @Test
    void tendersComeFromPaymentRecordsAndGapsAreCounted() {
        when(paymentRepo.sumBySession(tenant, session.getId())).thenReturn(List.of(
                new Object[]{"CARD", "SALE", 3L, d("600.00")},
                new Object[]{"CARD", "REFUND", 1L, d("115.00")},
                new Object[]{"CASH", "SALE", 5L, d("400.00")}));
        when(transactionRepo.countSalesWithoutPaymentRecords(session.getId())).thenReturn(2L);
        when(transactionRepo.countSalesNotMatchingPaymentRecords(session.getId())).thenReturn(1L);

        ReconciliationResponse r = service.reconciliation(tenant, session.getId());

        assertThat(r.paymentRecordsKept()).isTrue();
        assertThat(r.tenders()).extracting(ReconciliationResponse.Tender::method).containsExactly("CARD", "CASH");
        assertThat(r.tenders().get(0).net()).isEqualByComparingTo("485.00");
        assertThat(r.tenders().get(0).paidBack()).isEqualByComparingTo("115.00");
        assertThat(r.salesWithoutRecords()).isEqualTo(2);
        assertThat(r.salesNotMatchingRecords()).isEqualTo(1);
        assertThat(r.findings()).anyMatch(s -> s.contains("no payment record")).anyMatch(s -> s.contains("do not add up"));
    }

    @Test
    void withNoPaymentRecordsTheGapQueriesAreNotRun() {
        service.reconciliation(tenant, session.getId());
        verify(transactionRepo, never()).countSalesWithoutPaymentRecords(any());
        verify(transactionRepo, never()).countSalesNotMatchingPaymentRecords(any());
    }

    @Test
    void aFailedLedgerPostShowsUpAsAFinding() {
        session.recordJournal("FAILED", "account 4000 is not in the chart of accounts");
        ReconciliationResponse r = service.reconciliation(tenant, session.getId());
        assertThat(r.journalStatus()).isEqualTo("FAILED");
        assertThat(r.findings()).anyMatch(s -> s.contains("not posted to the ledger") && s.contains("4000"));
    }

    @Test
    void anotherBusinessesSessionIsNotFound() {
        assertThatThrownBy(() -> service.reconciliation(TenantId.generate(), session.getId())).isInstanceOf(NotFoundException.class);
    }
}
