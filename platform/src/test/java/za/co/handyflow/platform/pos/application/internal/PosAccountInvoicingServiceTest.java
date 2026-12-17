package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoice;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceResult;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosAccountInvoicingServiceTest {

    @Mock PosTransactionRepository sales;
    @Mock PosTransactionItemRepository items;
    @Mock PosAccountInvoicingTx tx;
    @Mock PosSettingsService settings;
    @Mock InvoicingFacade invoicing;
    @InjectMocks PosAccountInvoicingService service;

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID saleId = UUID.randomUUID();
    private final UUID customer = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getId()).thenReturn(saleId);
        when(t.getPaymentMethod()).thenReturn("ACCOUNT");
        when(t.getStatus()).thenReturn("COMPLETED");
        when(t.getCustomerId()).thenReturn(customer);
        when(t.getTotalAmount()).thenReturn(new BigDecimal("23.00"));
        when(t.getTransactionNumber()).thenReturn("TXN-0001");
        when(sales.findByIdAndTenantId(saleId, tenant)).thenReturn(Optional.of(t));
        PosTransactionItem i = mock(PosTransactionItem.class);
        when(i.getItemName()).thenReturn("Mug");
        when(i.getQty()).thenReturn(new BigDecimal("2"));
        when(i.getUnitPrice()).thenReturn(new BigDecimal("10.00"));
        when(i.getDiscountAmount()).thenReturn(BigDecimal.ZERO);
        when(i.getVatRate()).thenReturn(new BigDecimal("15"));
        when(i.getVatAmount()).thenReturn(new BigDecimal("3.00"));
        when(i.getLineTotal()).thenReturn(new BigDecimal("23.00"));
        when(items.findByTransactionId(saleId)).thenReturn(List.of(i));
    }

    @Test void withTheSettingOffNothingIsInvoiced() {
        when(settings.invoiceAccountSales(tenant)).thenReturn(false);
        service.afterSale(tenant, saleId);
        verify(tx, never()).claim(any(), any());
        verify(invoicing, never()).createDraftInvoice(any(), any());
    }

    @Test void withTheSettingOnADraftIsMadeAndLinked() {
        when(settings.invoiceAccountSales(tenant)).thenReturn(true);
        UUID inv = UUID.randomUUID();
        when(invoicing.createDraftInvoice(eq(tenant), any(DraftInvoice.class)))
                .thenReturn(new DraftInvoiceResult(inv, "INV-1", new BigDecimal("20.00"), new BigDecimal("3.00"), new BigDecimal("23.00")));
        service.afterSale(tenant, saleId);
        verify(tx).claim(tenant, saleId);
        verify(tx).link(tenant, saleId, inv, "INV-1", null);
    }

    @Test void aFailedInvoiceIsRecordedAndNeverBreaksTheSale() {
        when(settings.invoiceAccountSales(tenant)).thenReturn(true);
        when(invoicing.createDraftInvoice(any(), any())).thenThrow(new IllegalArgumentException("Customer unknown"));
        service.afterSale(tenant, saleId);          // swallowed: the sale is already stored
        verify(tx).fail(eq(tenant), eq(saleId), anyString());
        verify(tx, never()).link(any(), any(), any(), any(), any());
    }

    @Test void aManagerRetryTellsThemWhyItFailed() {
        when(invoicing.createDraftInvoice(any(), any())).thenThrow(new IllegalArgumentException("Customer unknown"));
        assertThatThrownBy(() -> service.invoice(tenant, saleId)).isInstanceOf(BusinessException.class).hasMessageContaining("Customer unknown");
    }

    @Test void aLostClaimMakesNoInvoice() {
        doThrow(new BusinessException("already invoiced")).when(tx).claim(tenant, saleId);
        assertThatThrownBy(() -> service.invoice(tenant, saleId)).isInstanceOf(BusinessException.class);
        verify(invoicing, never()).createDraftInvoice(any(), any());
    }

    @Test void anInvoiceThatCouldNotBeLinkedIsKeptAndTheManagerIsToldNotToMakeItAgain() {
        UUID inv = UUID.randomUUID();
        when(invoicing.createDraftInvoice(any(), any()))
                .thenReturn(new DraftInvoiceResult(inv, "INV-9", new BigDecimal("20.00"), new BigDecimal("3.00"), new BigDecimal("23.00")));
        doThrow(new RuntimeException("db down")).when(tx).link(any(), any(), any(), any(), any());
        assertThatThrownBy(() -> service.invoice(tenant, saleId)).isInstanceOf(BusinessException.class).hasMessageContaining("Do not invoice it again");
        verify(tx).notLinked(eq(tenant), eq(saleId), eq(inv), eq("INV-9"), anyString());
    }

    @Test void aSaleWithNoCustomerIsRefusedBeforeAnythingIsClaimed() {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getPaymentMethod()).thenReturn("ACCOUNT");
        when(t.getStatus()).thenReturn("COMPLETED");
        when(sales.findByIdAndTenantId(saleId, tenant)).thenReturn(Optional.of(t));
        assertThatThrownBy(() -> service.invoice(tenant, saleId)).isInstanceOf(BusinessException.class).hasMessageContaining("no customer");
        verify(tx, never()).claim(any(), any());
    }

    @Test void aSaleWideDiscountIsRecordedAsFailedWithTheReason() {
        PosTransaction t = sales.findByIdAndTenantId(saleId, tenant).get();
        when(t.getTotalAmount()).thenReturn(new BigDecimal("20.70"));
        assertThatThrownBy(() -> service.invoice(tenant, saleId)).isInstanceOf(BusinessException.class);
        verify(tx).fail(tenant, saleId, PosAccountInvoiceRules.SALE_WIDE_DISCOUNT);
        verify(invoicing, never()).createDraftInvoice(any(), any());
    }

    private PosTransaction linkedSale(UUID invoiceId) {
        PosTransaction t = sales.findByIdAndTenantId(saleId, tenant).orElseThrow();
        when(t.getInvoiceId()).thenReturn(invoiceId);
        when(t.getInvoiceState()).thenReturn("CREATED");
        when(t.getInvoiceNumber()).thenReturn("INV-0007");
        return t;
    }

    @Test void statusReadsPaidCreditedAndOwingFromInvoicing() {
        UUID invoiceId = UUID.randomUUID();
        linkedSale(invoiceId);
        when(invoicing.findInvoiceSummaries(eq(tenant), any())).thenReturn(List.of(new InvoicingFacade.InvoiceSummary(
                invoiceId, "INV-0007", "ISSUED", null, new BigDecimal("23.00"), new BigDecimal("10.00"), new BigDecimal("3.00"))));
        var out = service.status(tenant, saleId);
        org.assertj.core.api.Assertions.assertThat(out.invoiceStatus()).isEqualTo("ISSUED");
        org.assertj.core.api.Assertions.assertThat(out.owing()).isEqualByComparingTo("10.00");
        org.assertj.core.api.Assertions.assertThat(out.note()).isNull();
    }

    @Test void aSaleWithNoLinkedInvoiceAnswersWithItsOwnStateAndNeverCallsInvoicing() {
        var out = service.status(tenant, saleId);
        org.assertj.core.api.Assertions.assertThat(out.invoiceStatus()).isNull();
        org.assertj.core.api.Assertions.assertThat(out.owing()).isNull();
        org.mockito.Mockito.verify(invoicing, org.mockito.Mockito.never()).findInvoiceSummaries(any(), any());
    }

    @Test void whenInvoicingCannotBeReadTheLinkIsKeptWithANoteAndNoError() {
        linkedSale(UUID.randomUUID());
        when(invoicing.findInvoiceSummaries(eq(tenant), any())).thenThrow(new IllegalStateException("down"));
        var out = service.status(tenant, saleId);
        org.assertj.core.api.Assertions.assertThat(out.invoiceNumber()).isEqualTo("INV-0007");
        org.assertj.core.api.Assertions.assertThat(out.note()).contains("could not be read");
        org.assertj.core.api.Assertions.assertThat(out.owing()).isNull();
    }

    @Test void anInvoiceMissingInInvoicingGivesANoteNotAnError() {
        linkedSale(UUID.randomUUID());
        when(invoicing.findInvoiceSummaries(eq(tenant), any())).thenReturn(List.of());
        org.assertj.core.api.Assertions.assertThat(service.status(tenant, saleId).note()).contains("could not be found");
    }
}
