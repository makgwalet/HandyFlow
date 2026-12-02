package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRefundRepository;
import za.co.handyflow.platform.recruitmentagency.dto.RefundDtos.RecordRefundRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Refunding a client after a paid invoice was credited. */
class RecruitmentAgencyRefundServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private RecAgencyInvoiceRepository invoices;
    private RecAgencyRefundRepository refunds;
    private AccountingFacade accounting;
    private RecruitmentAgencyRefundService service;
    private RecAgencyInvoice invoice;

    @BeforeEach
    void setUp() {
        invoices = mock(RecAgencyInvoiceRepository.class);
        refunds = mock(RecAgencyRefundRepository.class);
        accounting = mock(AccountingFacade.class);
        service = new RecruitmentAgencyRefundService(invoices, refunds, accounting);
        invoice = RecAgencyInvoice.create(tenant.getValue(), UUID.randomUUID(), UUID.randomUUID(), "RAI00001", "Placement fee",
                LocalDate.now(), LocalDate.now().plusDays(30), new BigDecimal("1000.00"), new BigDecimal("150.00"));
        invoice.markSent();
        invoice.recordPayment(new BigDecimal("1150.00"));
        invoice.applyCredit(new BigDecimal("575.00"));
        when(invoices.findByTenantAndIdForUpdate(eq(tenant.getValue()), any())).thenReturn(Optional.of(invoice));
        when(refunds.save(any())).thenAnswer(i -> i.getArgument(0));
        when(accounting.getAccounts(tenant)).thenReturn(java.util.List.of());
    }

    private RecordRefundRequest req(String amount) {
        return new RecordRefundRequest(new BigDecimal(amount), LocalDate.now(), "EFT", "EFT-1", null);
    }

    @Test
    void aRefundLowersWhatIsStillDueAndIsSaved() {
        var r = service.record(tenant, UUID.randomUUID(), req("200.00"), UUID.randomUUID(), "Sam");
        assertThat(r.amount()).isEqualByComparingTo("200.00");
        assertThat(invoice.refundDue()).isEqualByComparingTo("375.00");
        verify(invoices).save(invoice);
    }

    @Test
    void refundingMoreThanIsDueChangesNothing() {
        assertThatThrownBy(() -> service.record(tenant, UUID.randomUUID(), req("575.01"), null, "Sam")).isInstanceOf(HandyFlowException.class);
        assertThat(invoice.refundDue()).isEqualByComparingTo("575.00");
        verify(refunds, never()).save(any());
    }

    @Test
    void withoutABankAccountTheMissingPostingIsQueuedNotLost() {
        service.record(tenant, UUID.randomUUID(), req("100.00"), null, "Sam");
        verify(accounting).recordPostingFailure(eq(tenant), anyString(), anyString(), anyString());
        verify(accounting, never()).postOnceOrRecord(any(), anyString(), any());
    }

    @Test
    void anotherAgencysInvoiceCannotBeReached() {
        when(invoices.findByTenantAndIdForUpdate(eq(tenant.getValue()), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.record(tenant, UUID.randomUUID(), req("1.00"), null, "Sam")).isInstanceOf(ResourceNotFoundException.class);
    }
}
