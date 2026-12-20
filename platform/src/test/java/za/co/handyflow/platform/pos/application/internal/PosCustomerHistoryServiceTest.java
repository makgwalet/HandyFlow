package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import java.time.Instant;


import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;


/** A linked customer's purchase history through the service (phase 3, C2). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosCustomerHistoryServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID customer = UUID.randomUUID();

    private PosTransaction txn(String number, UUID original, String total) {
        PosTransaction t = original == null
                ? PosTransaction.create(tenant, number, customer, "Smith", "CARD", null, null, null, null, UUID.randomUUID(), "Ann", null)
                : PosTransaction.createRefund(tenant, number, original, "x", customer, "Smith", "CARD", null, UUID.randomUUID(), "Ann");
        t.setTotals(new BigDecimal(total), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal(total));
        return t;
    }

    @Test void totalsCoverEverythingAndRowsAreSummarised() {
        PosTransaction sale = txn("S1", null, "230.00");
        PosTransaction refund = txn("R1", sale.getId(), "115.00");
        Instant last = Instant.parse("2026-12-10T08:00:00Z");
        when(transactionRepo.customerSalesTotals(tenant, customer)).thenReturn(java.util.Collections.singletonList(new Object[]{3L, new BigDecimal("900.00"), last}));
        when(transactionRepo.customerRefundTotals(tenant, customer)).thenReturn(java.util.Collections.singletonList(new Object[]{1L, new BigDecimal("115.00"), last}));
        when(transactionRepo.customerHistory(eq(tenant), eq(customer), any()))
                .thenReturn(new PageImpl<>(List.of(refund, sale), PageRequest.of(0, 20), 4));
        when(transactionItemRepo.findByTransactionId(any())).thenReturn(List.of(
                PosTransactionItem.create(sale.getId(), tenant.getValue(), null, "Bolts", null, BigDecimal.ONE, new BigDecimal("100"), new BigDecimal("15"), null)));

        CustomerPurchasesResponse r = service.customerPurchases(tenant, customer, null, null);

        assertThat(r.salesCount()).isEqualTo(3);
        assertThat(r.salesTotal()).isEqualByComparingTo("900.00");
        assertThat(r.refundsCount()).isEqualTo(1);
        assertThat(r.netTotal()).isEqualByComparingTo("785.00");
        assertThat(r.lastPurchaseAt()).isEqualTo(last);
        assertThat(r.totalRows()).isEqualTo(4);
        assertThat(r.rows()).extracting(CustomerPurchasesResponse.Row::kind).containsExactly("REFUND", "SALE");
        assertThat(r.rows().get(0).items()).isEqualTo("Bolts");
        assertThat(r.size()).isEqualTo(20);
    }

    @Test void aCustomerWithNoPurchasesGetsZerosNotAnError() {
        when(transactionRepo.customerSalesTotals(tenant, customer)).thenReturn(List.of());
        when(transactionRepo.customerRefundTotals(tenant, customer)).thenReturn(List.of());
        when(transactionRepo.customerHistory(eq(tenant), eq(customer), any())).thenReturn(Page.empty());

        CustomerPurchasesResponse r = service.customerPurchases(tenant, customer, 2, 500);

        assertThat(r.salesCount()).isZero();
        assertThat(r.netTotal()).isEqualByComparingTo("0");
        assertThat(r.lastPurchaseAt()).isNull();
        assertThat(r.rows()).isEmpty();
        assertThat(r.size()).isEqualTo(50);
        assertThat(r.page()).isEqualTo(2);
    }

    @Test void lookingAtTheFirstPageIsRecordedButPagingIsNot() {
        when(transactionRepo.customerSalesTotals(tenant, customer)).thenReturn(java.util.Collections.singletonList(new Object[]{0L, BigDecimal.ZERO, null}));
        when(transactionRepo.customerRefundTotals(tenant, customer)).thenReturn(java.util.Collections.singletonList(new Object[]{0L, BigDecimal.ZERO, null}));
        when(transactionRepo.customerHistory(eq(tenant), eq(customer), any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
        service.customerPurchases(tenant, customer, 0, 20);
        service.customerPurchases(tenant, customer, 1, 20);
        org.mockito.Mockito.verify(trail, org.mockito.Mockito.times(1)).record(eq(tenant), eq("POS_CUSTOMER_HISTORY_VIEWED"), eq("CUSTOMER"), eq(customer), any(), any());
    }
}
