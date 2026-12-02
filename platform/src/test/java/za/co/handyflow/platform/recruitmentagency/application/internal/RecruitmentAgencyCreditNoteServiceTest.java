package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCreditNoteRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.dto.CreditNoteResponse;
import za.co.handyflow.platform.recruitmentagency.dto.IssueCreditNoteRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Issuing a credit note: the invoice is credited, the flag clears, the ledger is reversed, and other agencies' invoices stay out of reach. */
class RecruitmentAgencyCreditNoteServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID user = UUID.randomUUID();
    private RecAgencyInvoiceRepository invoices;
    private RecAgencyCreditNoteRepository notes;
    private TenantSequenceService sequence;
    private AccountingFacade accounting;
    private RecruitmentAgencyCreditNoteService service;
    private RecAgencyInvoice invoice;

    @BeforeEach
    void setUp() {
        invoices = mock(RecAgencyInvoiceRepository.class);
        notes = mock(RecAgencyCreditNoteRepository.class);
        sequence = mock(TenantSequenceService.class);
        accounting = mock(AccountingFacade.class);
        service = new RecruitmentAgencyCreditNoteService(invoices, notes, sequence, accounting);

        invoice = RecAgencyInvoice.create(tenant.getValue(), UUID.randomUUID(), UUID.randomUUID(), "RAI00001", "Placement fee",
                LocalDate.now(), LocalDate.now().plusDays(30), new BigDecimal("1000.00"), new BigDecimal("150.00"));
        invoice.markSent();
        invoice.flagForCreditNote("Candidate left on day 20");
        when(invoices.findByTenantAndIdForUpdate(eq(tenant.getValue()), any())).thenReturn(Optional.of(invoice));
        when(sequence.nextValue(eq(tenant), anyString())).thenReturn(7L);
        when(notes.save(any())).thenAnswer(i -> i.getArgument(0));
        when(accounting.getAccounts(tenant)).thenReturn(List.of(
                account("1100"), account("4000"), account("2100")));
    }

    private static AccountResponse account(String code) {
        return new AccountResponse(UUID.randomUUID(), code, code, "ASSET", null, true, BigDecimal.ZERO, null);
    }

    @Test
    void creditingReducesTheInvoiceClearsTheFlagAndPostsAJournal() {
        CreditNoteResponse r = service.issue(tenant, UUID.randomUUID(), new IssueCreditNoteRequest(new BigDecimal("575.00"), "Guarantee"), user, "Sam");
        assertThat(r.creditNoteNumber()).isEqualTo("RCN00007");
        assertThat(r.vatAmount()).isEqualByComparingTo("75.00");
        assertThat(r.subtotal()).isEqualByComparingTo("500.00");
        assertThat(invoice.getCreditedAmount()).isEqualByComparingTo("575.00");
        assertThat(invoice.isCreditNoteRequired()).isFalse();
        verify(invoices).save(invoice);
        verify(accounting).postOnceOrRecord(eq(tenant), any(), any());
    }

    @Test
    void creditingMoreThanIsLeftIsRefusedAndNothingIsSaved() {
        assertThatThrownBy(() -> service.issue(tenant, UUID.randomUUID(), new IssueCreditNoteRequest(new BigDecimal("2000.00"), "x"), user, "Sam"))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "OVER_CREDIT");
        verify(notes, never()).save(any());
        verify(accounting, never()).postOnceOrRecord(any(), any(), any());
    }

    @Test
    void aLedgerFailureDoesNotUndoTheCreditNote() {
        doThrow(new RuntimeException("ledger down")).when(accounting).postOnceOrRecord(any(), any(), any());
        CreditNoteResponse r = service.issue(tenant, UUID.randomUUID(), new IssueCreditNoteRequest(new BigDecimal("100.00"), "x"), user, "Sam");
        assertThat(r.total()).isEqualByComparingTo("100.00");
        assertThat(invoice.getCreditedAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    void anotherAgenciesInvoiceIsNotFound() {
        when(invoices.findByTenantAndIdForUpdate(eq(tenant.getValue()), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.issue(tenant, UUID.randomUUID(), new IssueCreditNoteRequest(new BigDecimal("1.00"), "x"), user, "Sam"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
