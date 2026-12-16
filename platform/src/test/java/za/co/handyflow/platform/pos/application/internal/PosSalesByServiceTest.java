package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosTill;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.SalesByResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sales by till and cashier (phase 2A): read-only, bounded, refunds taken off. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosSalesByServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTillRepository tillRepo;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final LocalDate from = LocalDate.of(2026, 12, 1), to = LocalDate.of(2026, 12, 7);

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void byTill_netsRefundsNamesTheTillsAndShowsSalesWithNoTill() {
        UUID t1 = UUID.randomUUID(), gone = UUID.randomUUID();
        PosTill till = mock(PosTill.class);
        when(till.getId()).thenReturn(t1); when(till.getCode()).thenReturn("T1"); when(till.getName()).thenReturn("Front counter");
        when(tillRepo.findAllForTenant(tenant)).thenReturn(List.of(till));
        when(transactionRepo.salesByTill(eq(tenant), any(), any())).thenReturn(List.of(
                new Object[]{t1, 3L, d("300.00"), d("39.13")},
                new Object[]{null, 2L, d("80.00"), d("10.43")},
                new Object[]{gone, 1L, d("10.00"), d("1.30")}));
        when(transactionRepo.refundsByTill(eq(tenant), any(), any())).thenReturn(List.<Object[]>of(new Object[]{t1, 1L, d("100.00"), d("13.04")}));

        SalesByResponse r = service.salesBy(tenant, from, to, "till");

        assertThat(r.groupBy()).isEqualTo("TILL");
        assertThat(r.groups()).extracting(SalesByResponse.Line::label).containsExactly("T1 · Front counter", "No till", "Till (removed)");
        assertThat(r.groups().get(0).netTotal()).isEqualByComparingTo("200.00");
        assertThat(r.groups().get(0).refundCount()).isEqualTo(1);
        assertThat(r.totals().netTotal()).isEqualByComparingTo("290.00");
        assertThat(r.timeZone()).isEqualTo("Africa/Johannesburg");
    }

    @Test
    void byCashier_usesTheNameOnTheSaleAndSaysWhenNoneWasRecorded() {
        UUID ann = UUID.randomUUID();
        when(transactionRepo.salesByCashier(eq(tenant), any(), any())).thenReturn(List.of(
                new Object[]{ann, "Ann", 4L, d("400.00"), d("52.17")},
                new Object[]{null, null, 1L, d("20.00"), d("2.61")}));
        when(transactionRepo.refundsByCashier(eq(tenant), any(), any())).thenReturn(List.of());

        SalesByResponse r = service.salesBy(tenant, from, to, "CASHIER");

        assertThat(r.groups()).extracting(SalesByResponse.Line::label).containsExactly("Ann", "Not recorded");
        verify(transactionRepo, never()).salesByTill(any(), any(), any());
    }

    @Test
    void theDateRangeIsWholeSouthAfricanDays() {
        when(transactionRepo.salesByCashier(eq(tenant), any(), any())).thenReturn(List.of());
        when(transactionRepo.refundsByCashier(eq(tenant), any(), any())).thenReturn(List.of());

        service.salesBy(tenant, from, to, "CASHIER");

        ArgumentCaptor<Instant> start = ArgumentCaptor.forClass(Instant.class), end = ArgumentCaptor.forClass(Instant.class);
        verify(transactionRepo).salesByCashier(eq(tenant), start.capture(), end.capture());
        assertThat(start.getValue()).isEqualTo(Instant.parse("2026-11-30T22:00:00Z"));   // 00:00 on 1 Dec in UTC+2
        assertThat(end.getValue()).isEqualTo(Instant.parse("2026-12-07T22:00:00Z"));     // start of 8 Dec, so 7 Dec is included
    }

    @Test
    void badInputIsRefusedBeforeAnyQuery() {
        assertThatThrownBy(() -> service.salesBy(tenant, to, from, "TILL")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.salesBy(tenant, from, from.plusDays(400), "TILL")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.salesBy(tenant, from, to, "HOUR")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.salesBy(tenant, from, to, null)).isInstanceOf(BusinessException.class);
        verify(transactionRepo, never()).salesByTill(any(), any(), any());
        verify(transactionRepo, never()).salesByCashier(any(), any(), any());
    }

    @Test
    void anEmptyPeriodGivesEmptyGroupsAndZeroTotals() {
        when(tillRepo.findAllForTenant(tenant)).thenReturn(List.of());
        when(transactionRepo.salesByTill(eq(tenant), any(), any())).thenReturn(List.of());
        when(transactionRepo.refundsByTill(eq(tenant), any(), any())).thenReturn(List.of());
        SalesByResponse r = service.salesBy(tenant, from, to, "TILL");
        assertThat(r.groups()).isEmpty();
        assertThat(r.totals().netTotal()).isEqualByComparingTo("0");
    }
}
