package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionItemRepository;
import za.co.handyflow.platform.pos.dto.MarginResponse;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The margin report (phase 2E): read-only, bounded, honest about unknown cost. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosMarginServiceTest {

    @Mock PosTransactionItemRepository transactionItemRepo;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final LocalDate from = LocalDate.of(2026, 12, 1), to = LocalDate.of(2026, 12, 7);

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void marginIsWorkedOutPerItemAndOpenItemsAreGroupedByName() {
        UUID a = UUID.randomUUID();
        when(transactionItemRepo.marginSales(eq(tenant), any(Instant.class), any(Instant.class))).thenReturn(List.of(
                new Object[]{a, "Alpha", d("10"), d("1000.00"), d("1000.00"), d("600.00")},
                new Object[]{null, "Delivery", d("2"), d("100.00"), d("0"), d("0")}));
        when(transactionItemRepo.marginRefunds(eq(tenant), any(Instant.class), any(Instant.class))).thenReturn(
                List.<Object[]>of(new Object[]{a, "Alpha", d("2"), d("200.00"), d("200.00"), d("120.00")}));

        MarginResponse r = service.margin(tenant, from, to);

        assertThat(r.items()).extracting(MarginResponse.Line::label).containsExactly("Alpha", "Delivery");
        assertThat(r.items().get(0).margin()).isEqualByComparingTo("320.00");
        assertThat(r.items().get(0).marginPct()).isEqualByComparingTo("40.0");
        assertThat(r.items().get(1).key()).isEqualTo("NAME:Delivery");
        assertThat(r.items().get(1).marginPct()).isNull();
        assertThat(r.totals().unknownCostRevenue()).isEqualByComparingTo("100.00");
        assertThat(r.timeZone()).isEqualTo("Africa/Johannesburg");
    }

    @Test
    void badDatesAreRefusedBeforeAnyQuery() {
        assertThatThrownBy(() -> service.margin(tenant, to, from)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.margin(tenant, from, from.plusDays(400))).isInstanceOf(BusinessException.class);
        verify(transactionItemRepo, never()).marginSales(any(), any(), any());
    }

    @Test
    void anEmptyPeriodGivesNoItemsAndNoPercentage() {
        when(transactionItemRepo.marginSales(eq(tenant), any(), any())).thenReturn(List.of());
        when(transactionItemRepo.marginRefunds(eq(tenant), any(), any())).thenReturn(List.of());
        MarginResponse r = service.margin(tenant, from, to);
        assertThat(r.items()).isEmpty();
        assertThat(r.totals().marginPct()).isNull();
    }
}
