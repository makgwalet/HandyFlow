package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.CreateJobQuoteRequest;
import za.co.handyflow.platform.creative.dto.InvoiceJobRequest;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeServiceQuoteTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreProofApproverRepository approverRepo;
    @Mock private CreProofCommentRepository commentRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @Mock private ApprovalFacade approvalFacade;
    @Mock private FileStorageService fileStorage;
    @Mock private AuditTrailFacade auditTrail;
    @Mock private InvoicingFacade invoicing;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeService service() {
        return new CreativeService(jobRepo, proofRepo, approverRepo, commentRepo, deliverableRepo, emailService, jdbc, approvalFacade, fileStorage, auditTrail, invoicing);
    }

    private CreJob job(UUID customerId) {
        CreJob job = CreJob.create(MINE, customerId, "Client", "c@example.com", "Brand identity", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(job.getId(), MINE)).thenReturn(Optional.of(job));
        return job;
    }

    private static CreateJobQuoteRequest request() {
        return new CreateJobQuoteRequest(List.of(new CreateJobQuoteRequest.Line(null, "Logo design", "each", new BigDecimal("1"), new BigDecimal("5000"))),
                "Three concepts", "Printing", 2, null);
    }

    @Test @DisplayName("a job linked to a customer gets a draft quote; the quoted amount follows the quote and the scope is kept")
    void createsDraftQuote() {
        CreJob j = job(UUID.randomUUID());
        UUID quoteId = UUID.randomUUID();
        when(invoicing.createDraftQuote(any(), any())).thenReturn(new InvoicingFacade.DraftQuoteResult(quoteId, "Q-0001", new BigDecimal("5000.00"), new BigDecimal("750.00"), new BigDecimal("5750.00")));
        when(invoicing.findQuoteStatus(MINE, quoteId)).thenReturn(Optional.of("DRAFT"));

        var res = service().createQuote(MINE, j.getId(), request());

        ArgumentCaptor<InvoicingFacade.DraftQuote> sent = ArgumentCaptor.forClass(InvoicingFacade.DraftQuote.class);
        verify(invoicing).createDraftQuote(org.mockito.ArgumentMatchers.eq(MINE), sent.capture());
        assertThat(sent.getValue().customerId()).isEqualTo(j.getCustomerId());
        assertThat(sent.getValue().title()).isEqualTo("Brand identity");
        assertThat(sent.getValue().lines()).hasSize(1);
        assertThat(j.getQuoteId()).isEqualTo(quoteId);
        assertThat(j.getQuotedAmount()).isEqualByComparingTo("5000.00");
        assertThat(j.getInclusions()).isEqualTo("Three concepts");
        assertThat(j.getIncludedRevisions()).isEqualTo(2);
        assertThat(res.status()).isEqualTo("DRAFT");
        assertThat(res.total()).isEqualByComparingTo("5750.00");
        verify(jobRepo).save(j);
    }

    @Test @DisplayName("a job with no customer cannot be quoted")
    void needsCustomer() {
        CreJob j = job(null);
        assertThatThrownBy(() -> service().createQuote(MINE, j.getId(), request()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(invoicing);
    }

    @Test @DisplayName("a job that already has a quote is not quoted twice")
    void oneQuotePerJob() {
        CreJob j = job(UUID.randomUUID());
        j.attachQuote(UUID.randomUUID(), "Q-0001", BigDecimal.TEN, null, null, null);
        assertThatThrownBy(() -> service().createQuote(MINE, j.getId(), request()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(invoicing, never()).createDraftQuote(any(), any());
    }

    @Test @DisplayName("a cancelled job cannot be quoted")
    void cancelledJob() {
        CreJob j = job(UUID.randomUUID());
        j.cancel();
        assertThatThrownBy(() -> service().createQuote(MINE, j.getId(), request())).isInstanceOf(HandyFlowException.class);
        verifyNoInteractions(invoicing);
    }

    @Test @DisplayName("Invoicing refusing the quote becomes a 400 and the job is left alone")
    void invoicingRefuses() {
        CreJob j = job(UUID.randomUUID());
        when(invoicing.createDraftQuote(any(), any())).thenThrow(new IllegalArgumentException("That customer was not found."));
        assertThatThrownBy(() -> service().createQuote(MINE, j.getId(), request()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(j.getQuoteId()).isNull();
        verify(jobRepo, never()).save(any());
    }

    @Test @DisplayName("a job without a quote has none to show")
    void noQuote() {
        CreJob j = job(UUID.randomUUID());
        assertThat(service().getQuote(MINE, j.getId())).isEmpty();
    }

    // ── invoicing the quote ──────────────────────────────────────────────────

    private CreJob quotedJob(UUID quoteId) {
        CreJob j = job(UUID.randomUUID());
        j.attachQuote(quoteId, "Q-0001", new BigDecimal("5000"), null, null, null);
        return j;
    }

    @Test @DisplayName("a job with no quote cannot be invoiced")
    void invoiceNoQuote() {
        CreJob j = job(UUID.randomUUID());
        assertThatThrownBy(() -> service().invoiceJob(MINE, j.getId(), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(invoicing);
    }

    @Test @DisplayName("a quote the client has not accepted is not invoiced")
    void invoiceQuoteNotAccepted() {
        UUID q = UUID.randomUUID();
        CreJob j = quotedJob(q);
        when(invoicing.findQuoteStatus(MINE, q)).thenReturn(Optional.of("SENT"));
        assertThatThrownBy(() -> service().invoiceJob(MINE, j.getId(), new InvoiceJobRequest(new BigDecimal("50"))))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(invoicing, never()).invoiceQuote(any(), any(), any());
    }

    @Test @DisplayName("a deposit is invoiced from the accepted quote, the job keeps the invoice id and stays where it was")
    void invoiceDeposit() {
        UUID q = UUID.randomUUID(), inv = UUID.randomUUID();
        CreJob j = quotedJob(q);
        when(invoicing.findQuoteStatus(MINE, q)).thenReturn(Optional.of("ACCEPTED"));
        when(invoicing.invoiceQuote(MINE, q, new BigDecimal("50"))).thenReturn(inv);
        when(invoicing.findQuoteBilling(MINE, q)).thenReturn(Optional.of(new InvoicingFacade.QuoteBillingInfo(new BigDecimal("50"), new BigDecimal("50"))));

        var res = service().invoiceJob(MINE, j.getId(), new InvoiceJobRequest(new BigDecimal("50")));

        assertThat(res.invoiceId()).isEqualTo(inv);
        assertThat(res.remainingPercent()).isEqualByComparingTo("50");
        assertThat(j.getInvoiceId()).isEqualTo(inv);
        assertThat(j.getStatus()).isEqualTo("BRIEFING");
    }

    @Test @DisplayName("the last part of a delivered job's quote makes the job INVOICED")
    void finalInvoiceOnDeliveredJob() {
        UUID q = UUID.randomUUID(), inv = UUID.randomUUID();
        CreJob j = quotedJob(q);
        j.startWork(); j.sendForApproval(); j.markApproved(); j.markDelivered();
        when(invoicing.findQuoteStatus(MINE, q)).thenReturn(Optional.of("ACCEPTED"));
        when(invoicing.invoiceQuote(MINE, q, null)).thenReturn(inv);
        when(invoicing.findQuoteBilling(MINE, q)).thenReturn(Optional.of(new InvoicingFacade.QuoteBillingInfo(new BigDecimal("100"), BigDecimal.ZERO)));

        var res = service().invoiceJob(MINE, j.getId(), null);

        assertThat(res.jobStatus()).isEqualTo("INVOICED");
        assertThat(j.getStatus()).isEqualTo("INVOICED");
    }

    @Test @DisplayName("the last part before delivery leaves the job as it is; delivering it afterwards makes it INVOICED")
    void finalInvoiceBeforeDelivery() {
        UUID q = UUID.randomUUID(), inv = UUID.randomUUID();
        CreJob j = quotedJob(q);
        j.startWork(); j.sendForApproval(); j.markApproved();
        when(invoicing.findQuoteStatus(MINE, q)).thenReturn(Optional.of("ACCEPTED"));
        when(invoicing.invoiceQuote(MINE, q, null)).thenReturn(inv);
        when(invoicing.findQuoteBilling(MINE, q)).thenReturn(Optional.of(new InvoicingFacade.QuoteBillingInfo(new BigDecimal("100"), BigDecimal.ZERO)));

        assertThat(service().invoiceJob(MINE, j.getId(), null).jobStatus()).isEqualTo("APPROVED");

        service().updateStatus(MINE, j.getId(), "DELIVER");
        assertThat(j.getStatus()).isEqualTo("INVOICED");
    }

    @Test @DisplayName("Invoicing refusing the percentage becomes a 409 and the job is not changed")
    void invoicingRefusesThePercentage() {
        UUID q = UUID.randomUUID();
        CreJob j = quotedJob(q);
        when(invoicing.findQuoteStatus(MINE, q)).thenReturn(Optional.of("ACCEPTED"));
        when(invoicing.invoiceQuote(any(), any(), any())).thenThrow(new IllegalStateException("Part of this quote has already been invoiced. Invoice the balance instead."));

        assertThatThrownBy(() -> service().invoiceJob(MINE, j.getId(), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(j.getInvoiceId()).isNull();
        verify(jobRepo, never()).save(any());
    }
}
