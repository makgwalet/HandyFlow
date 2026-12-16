package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.ZReportResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Z-report of a till's session reports that session's own sales; a session with no till keeps the time-range report (1B-2d). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosZReportScopeTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosSettingsService posSettingsService;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();

    private PosCashSession session(UUID till) {
        PosCashSession s = PosCashSession.open(tenant, "SES00001", UUID.randomUUID(), "Ann", BigDecimal.TEN, null);
        if (till != null) s.assignTill(till);
        when(cashSessionRepo.findByIdAndTenantId(s.getId(), tenant)).thenReturn(Optional.of(s));
        return s;
    }

    @Test void aTillSessionReadsOnlyItsOwnSales() {
        PosCashSession s = session(UUID.randomUUID());
        when(transactionRepo.sumByPaymentMethodBySession(s.getId())).thenReturn(List.<Object[]>of(new Object[]{"CARD", 2L, new BigDecimal("80.00")}));
        when(transactionRepo.topItemsBySession(any(), any())).thenReturn(List.of());
        when(transactionRepo.sumTotalSalesBySession(s.getId())).thenReturn(new BigDecimal("80.00"));
        when(transactionRepo.countBySession(s.getId())).thenReturn(2);
        when(transactionRepo.sumVatAndDiscountBySession(s.getId())).thenReturn(new Object[]{new BigDecimal("10.43"), BigDecimal.ZERO});
        when(transactionRepo.countRefundsBySession(s.getId())).thenReturn(1L);
        when(transactionRepo.sumRefundTotalBySession(s.getId())).thenReturn(new BigDecimal("15.00"));

        ZReportResponse r = service.getZReport(tenant, s.getId());

        assertThat(r.grossSales()).isEqualByComparingTo("80.00");
        assertThat(r.transactionCount()).isEqualTo(2);
        assertThat(r.refundCount()).isEqualTo(1);
        assertThat(r.totalRefunds()).isEqualByComparingTo("15.00");
        assertThat(r.netSales()).isEqualByComparingTo("65.00");
        assertThat(r.byPaymentMethod()).singleElement().satisfies(b -> assertThat(b.paymentMethod()).isEqualTo("CARD"));
        verify(transactionRepo, never()).sumSalesBetween(any(), any(), any());
        verify(transactionRepo, never()).sumByPaymentMethodBetween(any(), any(), any());
        verify(transactionRepo, never()).topItemsBetween(any(), any(), any(), any());
    }

    @Test void aSessionWithNoTillKeepsTheTimeRangeReport() {
        PosCashSession s = session(null);
        when(transactionRepo.sumByPaymentMethodBetween(any(), any(), any())).thenReturn(List.of());
        when(transactionRepo.topItemsBetween(any(), any(), any(), any())).thenReturn(List.of());
        when(transactionRepo.sumSalesBetween(any(), any(), any())).thenReturn(new BigDecimal("500.00"));
        when(transactionRepo.countSalesBetween(any(), any(), any())).thenReturn(5L);
        when(transactionRepo.sumVatAndDiscountBetween(any(), any(), any())).thenReturn(new Object[]{BigDecimal.ZERO, BigDecimal.ZERO});
        when(transactionRepo.sumRefundsBetween(any(), any(), any())).thenReturn(new Object[]{0L, BigDecimal.ZERO});

        ZReportResponse r = service.getZReport(tenant, s.getId());

        assertThat(r.grossSales()).isEqualByComparingTo("500.00");
        verify(transactionRepo, never()).sumTotalSalesBySession(any());
        verify(transactionRepo, never()).sumByPaymentMethodBySession(any());
    }
}
