package za.co.handyflow.platform.clinic.api;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.clinic.application.internal.ClinicBillingService;
import za.co.handyflow.platform.clinic.application.internal.ClinicClaimCorrectionService;
import za.co.handyflow.platform.clinic.application.internal.ClinicClaimMoneyService;
import za.co.handyflow.platform.clinic.application.internal.ClinicPatientReceivableService;
import za.co.handyflow.platform.clinic.application.internal.ClinicPatientRefundService;
import za.co.handyflow.platform.clinic.application.internal.ClinicClaimSubmissionPdfService;
import za.co.handyflow.platform.clinic.application.internal.ClinicPatientInvoicePdfService;
import za.co.handyflow.platform.clinic.application.internal.ClinicService;
import za.co.handyflow.platform.clinic.application.internal.ClinicStatementOfAccountPdfService;
import za.co.handyflow.platform.clinic.dto.billing.*;
import za.co.handyflow.platform.clinic.dto.billing.ClaimMoneyDtos.*;
import za.co.handyflow.platform.clinic.dto.ConsultationResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/clinic/billing")
@RequiredArgsConstructor
@Tag(name = "Clinic Billing", description = "Medical aid claims, payments, outstanding balances")
public class ClinicBillingController {

    private final ClinicBillingService billingService;
    private final ClinicService        clinicService;  // FIX #8 — for unbilled consultations
    private final ClinicPatientInvoicePdfService patientInvoicePdfService;
    private final ClinicClaimSubmissionPdfService claimSubmissionPdfService;
    private final ClinicClaimMoneyService money;
    private final ClinicClaimCorrectionService correctionService;
    private final ClinicPatientReceivableService receivables;
    private final ClinicPatientRefundService refunds;
    private final za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService creditNotes;
    private final za.co.handyflow.platform.clinic.application.internal.ClinicCreditNotePdfService creditNotePdf;
    private final ClinicStatementOfAccountPdfService statementOfAccountPdfService;

    // ── Claims ────────────────────────────────────────────────────────────────

    @GetMapping("/claims")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "List claims, optionally filter by status")
    public ResponseEntity<ApiResponse<List<ClinicClaimResponse>>> getClaims(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getClaims(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/claims/page")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "One page of claims, newest first, optionally filtered by status")
    public ResponseEntity<ApiResponse<ClaimListDtos.ClaimPage>> getClaimPage(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getClaimPage(TenantContext.getTenantIdAsObject(), status, page, size)));
    }

    @GetMapping("/claims/summary")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "Claim count, outstanding, paid and rejected over every claim of the status")
    public ResponseEntity<ApiResponse<ClaimListDtos.ClaimSummary>> getClaimSummary(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getClaimSummary(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/consultations/{consultationId}/claim")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "Get claim for a consultation")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> getClaim(
            @PathVariable UUID consultationId) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getClaim(TenantContext.getTenantIdAsObject(), consultationId)));
    }

    @PostMapping("/consultations/{consultationId}/claim")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_CREATE')")
    @Operation(summary = "Create a medical aid claim from a consultation")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> createClaim(
            @PathVariable UUID consultationId,
            @Valid @RequestBody CreateClaimRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Claim created",
                billingService.createClaim(TenantContext.getTenantIdAsObject(), consultationId, req)));
    }

    @PostMapping("/claims/{id}/submit")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_SUBMIT')")
    @Operation(summary = "Submit claim to medical aid switch")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> submitClaim(
            @PathVariable UUID id,
            @RequestParam(required = false) String referenceNumber) {
        return ResponseEntity.ok(ApiResponse.success("Claim submitted",
                billingService.submitClaim(TenantContext.getTenantIdAsObject(), id, referenceNumber)));
    }

    /**
     * FIX: "no batch claim submission" gap — practices with volume typically
     * want to submit several claims at once rather than one at a time.
     */
    @PostMapping("/claims/batch-submit")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_SUBMIT')")
    @Operation(summary = "Submit multiple claims to the medical aid switch in one call")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.dto.billing.BatchSubmitClaimsResponse>> batchSubmitClaims(
            @jakarta.validation.Valid @RequestBody za.co.handyflow.platform.clinic.dto.billing.BatchSubmitClaimsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Batch submit complete",
                billingService.batchSubmitClaims(TenantContext.getTenantIdAsObject(), req.claimIds())));
    }

    @PostMapping("/claims/{id}/{action}")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_PROGRESS')")
    @Operation(summary = "Update claim status: accept | reject | paid | partial")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> updateClaimStatus(
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) java.math.BigDecimal schemeAmount) {
        // schemeAmount: actual amount paid by scheme (required for paid/partial actions)
        return ResponseEntity.ok(ApiResponse.success("Claim updated",
                billingService.updateClaimStatus(
                        TenantContext.getTenantIdAsObject(), id, action, reason, schemeAmount)));
    }

    // ── Claim money (CLINIC-DEC-001 to 003, 006): write-off, credit note, void, scheme payment allocation ─────────────

    @GetMapping("/claims/{id}/ledger")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "What the scheme paid, what was written off or credited, and what it still owes")
    public ResponseEntity<ApiResponse<Ledger>> getClaimLedger(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Success", money.ledgerOf(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/claims/{id}/write-off")
    @PreAuthorize("hasAuthority('CLINIC_WRITE_OFF')")
    @Operation(summary = "Write off part or all of what the scheme still owes (amount and reason required; audited)")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> writeOffClaim(@PathVariable UUID id, @RequestBody AdjustmentRequest body) {
        money.writeOff(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.amount(), body == null ? null : body.reason());
        return ResponseEntity.ok(ApiResponse.success("Written off", billingService.getClaimById(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/claims/{id}/credit-note")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_REVERSE')")
    @Operation(summary = "Issue a credit note against the scheme balance (amount and reason required; numbered, audited)")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> creditNoteClaim(@PathVariable UUID id, @RequestBody AdjustmentRequest body) {
        money.creditNote(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.amount(), body == null ? null : body.reason());
        return ResponseEntity.ok(ApiResponse.success("Credit note issued", billingService.getClaimById(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/claims/{id}/void")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_REVERSE')")
    @Operation(summary = "Void a claim on which no money has moved (reason required); the consultation can be billed again")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> voidClaim(@PathVariable UUID id, @RequestBody VoidRequest body) {
        money.voidClaim(TenantContext.getTenantIdAsObject(), id, body == null ? null : body.reason());
        return ResponseEntity.ok(ApiResponse.success("Claim voided", billingService.getClaimById(TenantContext.getTenantIdAsObject(), id)));
    }

    /** CLINIC-DEC-002/003: a scheme payment recorded in error is reversed, with a reason. The payment stays on the history. */
    @PostMapping("/claims/{id}/payments/{paymentId}/reverse")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_REVERSE')")
    @Operation(summary = "Reverse a scheme payment recorded in error")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> reverseSchemePayment(
            @PathVariable UUID id, @PathVariable UUID paymentId, @RequestBody ReversePaymentRequest body) {
        TenantId tenant = TenantContext.getTenantIdAsObject();
        money.reversePayment(tenant, id, paymentId, body.reason());
        return ResponseEntity.ok(ApiResponse.success("Payment reversed", billingService.getClaimById(tenant, id)));
    }

    /** CLINIC-DEC-004: notes stay editable after submission; the amounts and lines do not. */
    @PutMapping("/claims/{id}/notes")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_PROGRESS')")
    @Operation(summary = "Change the notes on a claim (allowed after submission)")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> changeClaimNotes(@PathVariable UUID id, @RequestBody NotesRequest body) {
        TenantId tenant = TenantContext.getTenantIdAsObject();
        money.changeNotes(tenant, id, body.notes());
        return ResponseEntity.ok(ApiResponse.success("Notes saved", billingService.getClaimById(tenant, id)));
    }

    /** CLINIC-DEC-003/004: void the claim and create a linked draft for the same consultation. */
    @PostMapping("/claims/{id}/correct")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_CORRECT')")
    @Operation(summary = "Correct a claim: void it and create a linked draft replacement")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> correctClaim(@PathVariable UUID id, @RequestBody CorrectClaimRequest body) {
        return ResponseEntity.ok(ApiResponse.success("Claim corrected; the replacement is a draft",
                correctionService.correct(TenantContext.getTenantIdAsObject(), id, body.reason(), body.corrected())));
    }

    @PostMapping("/claims/{id}/resubmit")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_RESUBMIT')")
    @Operation(summary = "Submit a corrected claim again")
    public ResponseEntity<ApiResponse<ClinicClaimResponse>> resubmitClaim(
            @PathVariable UUID id, @RequestParam(required = false) String referenceNumber) {
        return ResponseEntity.ok(ApiResponse.success("Claim resubmitted",
                correctionService.resubmit(TenantContext.getTenantIdAsObject(), id, referenceNumber)));
    }

    @PostMapping("/claims/scheme-payments")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_ALLOCATE')")
    @Operation(summary = "Spread one scheme payment over claims: oldest first, or your own split with a reason. preview=true records nothing.")
    public ResponseEntity<ApiResponse<AllocationResponse>> allocateSchemePayment(@RequestBody AllocateRequest body) {
        return ResponseEntity.ok(ApiResponse.success(body.preview() ? "Preview" : "Payment recorded",
                money.allocate(TenantContext.getTenantIdAsObject(), body)));
    }

    /**
     * FIX: "no patient invoice/receipt PDF" gap — self-pay/co-pay amount
     * after the medical aid scheme's contribution had no printable document,
     * despite ClinicClaim already tracking patientPortion separately.
     */
    @GetMapping("/claims/{id}/patient-invoice-pdf")
    @PreAuthorize("hasAuthority('CLINIC_BILL_READ')")
    @Operation(summary = "Download patient-portion invoice/receipt PDF for a claim")
    public ResponseEntity<byte[]> downloadPatientInvoicePdf(@PathVariable UUID id) {
        byte[] pdf = patientInvoicePdfService.generate(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"patient-invoice-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    /**
     * FIX: "no claim submission form/EDI record" gap — a printable record
     * of what was actually submitted to the scheme, for dispute resolution.
     */
    @GetMapping("/claims/{id}/submission-pdf")
    @PreAuthorize("hasAuthority('CLINIC_CLAIM_READ')")
    @Operation(summary = "Download the claim submission record PDF")
    public ResponseEntity<byte[]> downloadClaimSubmissionPdf(@PathVariable UUID id) {
        byte[] pdf = claimSubmissionPdfService.generate(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"claim-submission-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    /**
     * FIX: "no patient statement of account" gap — nothing aggregated a
     * patient's full billing history across claims/visits into one document.
     */
    @GetMapping("/patients/{patientId}/statement-pdf")
    @PreAuthorize("hasAuthority('CLINIC_BILL_READ')")
    @Operation(summary = "Download a statement of account PDF for a patient — omit from/to for all-time")
    public ResponseEntity<byte[]> downloadPatientStatementPdf(
            @PathVariable UUID patientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] pdf = statementOfAccountPdfService.generate(TenantContext.getTenantIdAsObject(), patientId, from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"statement-" + patientId + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    /**
     * FIX: "no PDF is ever emailed" gap — manual send rather than
     * automatic, since a statement isn't tied to any single triggering
     * event (see ClinicStatementOfAccountPdfService.emailStatement for
     * the full reasoning).
     */
    @PostMapping("/patients/{patientId}/statement/email")
    @PreAuthorize("hasAuthority('CLINIC_DOCUMENT_EMAIL')")
    @Operation(summary = "Email the statement of account to the patient — omit from/to for all-time")
    public ResponseEntity<ApiResponse<Void>> emailPatientStatement(
            @PathVariable UUID patientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        statementOfAccountPdfService.emailStatement(TenantContext.getTenantIdAsObject(), patientId, from, to);
        return ResponseEntity.ok(ApiResponse.success("Statement emailed", null));
    }

    // ── Outstanding / Payments / Revenue ──────────────────────────────────────
    // These power BillingTab's three views. All three now backed by real
    // data via ClinicPayment (clinic_payments — an existing table this
    // module previously had no entity for).

    @GetMapping("/outstanding")
    @PreAuthorize("hasAuthority('CLINIC_BILL_READ')")
    @Operation(summary = "Outstanding balances per patient (derived from unpaid claims, net of recorded payments)")
    public ResponseEntity<ApiResponse<List<OutstandingBalanceResponse>>> getOutstanding() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getOutstanding(TenantContext.getTenantIdAsObject())));
    }

    /**
     * FIX: "broken payment endpoint" — BillingTab's "Record payment" modal
     * has posted here all along; this endpoint just never existed.
     */
    public record RefundRequest(java.math.BigDecimal amount, UUID bankAccountId, String reason) {}

    /** CLINIC-DEC-005: money handed back to a patient against one of their payments. Recorded first; the books follow and never undo it. */
    @PostMapping("/payments/{paymentId}/refund")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_REVERSE')")
    @Operation(summary = "Record money handed back to a patient against one of their payments (nothing is paid out from here)")
    public ResponseEntity<ApiResponse<ClinicPatientRefundService.Refund>> refundPayment(@PathVariable UUID paymentId, @RequestBody RefundRequest body) {
        var tenant = TenantContext.getTenantIdAsObject();
        ClinicPatientRefundService.Refund saved = refunds.refund(tenant, paymentId, body.amount(), body.bankAccountId(), body.reason(), TenantContext.getCurrentUserId());
        refunds.postToLedger(tenant, saved.id());
        return ResponseEntity.ok(ApiResponse.success("Refund recorded", saved));
    }

    @GetMapping("/refund-banks")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_REVERSE')")
    @Operation(summary = "Bank accounts money can be handed back from")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.clinic.dto.billing.MoneyPostingDtos.BankChoice>>> refundBanks() {
        return ResponseEntity.ok(ApiResponse.success("Success", refunds.banks(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/patients/{patientId}/refunds")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_READ')")
    @Operation(summary = "Money handed back to a patient, newest first")
    public ResponseEntity<ApiResponse<List<ClinicPatientRefundService.Refund>>> patientRefunds(@PathVariable UUID patientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", refunds.forPatient(TenantContext.getTenantIdAsObject(), patientId)));
    }

    public record CreditNoteRequest(UUID claimId, java.math.BigDecimal amount, String reason) {}

    /**
     * CLINIC-DEC-005 and the 26 Dec 2026 decision: a credit note reduces what a patient owes on one visit, and a second person must approve it.
     * This asks for one; nothing on the account changes until a different person approves it. Nothing is posted to the books from here.
     */
    @PostMapping("/credit-notes")
    @PreAuthorize("hasAuthority('CLINIC_CREDIT_NOTE_ISSUE')")
    @Operation(summary = "Ask for a credit note on one visit (never more than is left on it). It takes effect when a second person approves")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.Request>> issueCreditNote(@RequestBody CreditNoteRequest body) {
        var saved = creditNotes.request(TenantContext.getTenantIdAsObject(), body.claimId(), body.amount(), body.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Credit note asked for. It takes effect when a second person approves it.", saved));
    }

    public record DecisionBody(String note) {}

    @GetMapping("/credit-note-requests")
    @PreAuthorize("hasAnyAuthority('CLINIC_CREDIT_NOTE_APPROVE', 'CLINIC_CREDIT_NOTE_ISSUE')")
    @Operation(summary = "Requests for credit notes, newest first; one state or all, one patient or all")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.Request>>> creditNoteRequests(
            @RequestParam(required = false) String status, @RequestParam(required = false) UUID patientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", creditNotes.requests(TenantContext.getTenantIdAsObject(), status, patientId)));
    }

    @PostMapping("/credit-note-requests/{id}/approve")
    @PreAuthorize("hasAuthority('CLINIC_CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Approve a credit note someone else asked for: the credit note is issued now")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.CreditNote>> approveCreditNote(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Credit note issued", creditNotes.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/credit-note-requests/{id}/reject")
    @PreAuthorize("hasAuthority('CLINIC_CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Turn down a credit note someone else asked for, with a reason. Nothing on the account changes")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.Request>> rejectCreditNote(@PathVariable UUID id, @RequestBody DecisionBody body) {
        return ResponseEntity.ok(ApiResponse.success("Turned down", creditNotes.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), body == null ? null : body.note())));
    }

    @PostMapping("/credit-note-requests/{id}/withdraw")
    @PreAuthorize("hasAuthority('CLINIC_CREDIT_NOTE_ISSUE')")
    @Operation(summary = "Take back a credit note request you made")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.Request>> withdrawCreditNote(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Taken back", creditNotes.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/patients/{patientId}/credit-notes")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_READ')")
    @Operation(summary = "A patient's credit notes, newest first")
    public ResponseEntity<ApiResponse<List<za.co.handyflow.platform.clinic.application.internal.ClinicCreditNoteService.CreditNote>>> patientCreditNotes(@PathVariable UUID patientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", creditNotes.forPatient(TenantContext.getTenantIdAsObject(), patientId)));
    }

    @GetMapping("/patients/{patientId}/credit-notes/{id}/pdf")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_READ')")
    @Operation(summary = "A credit note as a PDF: practice, number, date, patient, visit and amount. The reason is not printed")
    public ResponseEntity<byte[]> creditNotePdfDownload(@PathVariable UUID patientId, @PathVariable UUID id) {
        byte[] pdf = creditNotePdf.generate(TenantContext.getTenantIdAsObject(), patientId, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"credit-note-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }

    @PostMapping("/payments")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_CREATE')")
    @Operation(summary = "Record a payment against a patient")
    public ResponseEntity<ApiResponse<PaymentResponse>> recordPayment(
            @jakarta.validation.Valid @RequestBody RecordPaymentRequest req) {
        var tenant = TenantContext.getTenantIdAsObject();
        UUID me = TenantContext.getCurrentUserId();
        // A visit chosen by the person is checked before any money is taken against it.
        if (req.claimId() != null) receivables.requireOpenVisit(tenant.getValue(), req.patientId(), req.claimId());
        PaymentResponse saved = billingService.recordPayment(tenant, req, me);
        // Linking the payment to the visits it pays for is a second step: if it fails the payment is still recorded, on account.
        try { receivables.linkNew(tenant.getValue(), saved.id(), me, req.claimId()); }
        catch (RuntimeException e) { org.slf4j.LoggerFactory.getLogger(ClinicBillingController.class).warn("Payment {} was recorded but not linked to a visit: {}", saved.id(), e.getMessage()); }
        return ResponseEntity.status(201).body(ApiResponse.success("Payment recorded", saved));
    }

    @PostMapping("/patients/{patientId}/payments/link-on-account")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_ALLOCATE')")
    @Operation(summary = "Link the patient's payments that are not tied to a visit to the visits that still owe, oldest first")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.clinic.dto.PaymentLinkDtos.LinkResult>> linkOnAccount(@PathVariable UUID patientId) {
        return ResponseEntity.ok(ApiResponse.success("Done",
                receivables.linkOnAccount(TenantContext.getTenantIdAsObject().getValue(), patientId, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_READ')")
    @Operation(summary = "Payment history for a period")
    public ResponseEntity<ApiResponse<List<PaymentResponse>>> getPayments(
            @RequestParam(required = false, defaultValue = "month") String period) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getPayments(TenantContext.getTenantIdAsObject(), period)));
    }

    @GetMapping("/payments/page")
    @PreAuthorize("hasAuthority('CLINIC_PAYMENT_READ')")
    @Operation(summary = "One page of the list /payments", description = "?q=&sort=&size=50&cursor=&total=true")
    public ResponseEntity<ApiResponse<ListPage<PaymentResponse>>> getPaymentsPage(@RequestParam(required = false, defaultValue = "month") String period, ListRequest ask) {
        return ResponseEntity.ok(ApiResponse.success(billingService.getPaymentsPage(TenantContext.getTenantIdAsObject(), period, ask)));
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasAuthority('CLINIC_BILL_READ')")
    @Operation(summary = "Revenue breakdown by period, bucketed for charting")
    public ResponseEntity<ApiResponse<List<RevenuePointResponse>>> getRevenue(
            @RequestParam(required = false, defaultValue = "month") String period) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                billingService.getRevenue(TenantContext.getTenantIdAsObject(), period)));
    }

    // ── FIX #8: Unbilled consultations for claim creation ────────────────────
    // ClaimsTab calls GET /billing/consultations?unbilled=true to populate
    // the "Select consultation" dropdown in the New Claim modal.

    @GetMapping("/consultations")
    @PreAuthorize("hasAuthority('CLINIC_BILL_READ')")
    @Operation(summary = "List consultations — optionally filter to unbilled only (for claim creation)")
    public ResponseEntity<ApiResponse<List<ConsultationResponse>>> getConsultations(
            @RequestParam(required = false, defaultValue = "false") boolean unbilled) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var page = clinicService.getConsultations(tenantId, unbilled, PageRequest.of(0, 200));
        return ResponseEntity.ok(ApiResponse.success("Success", page.getContent()));
    }
}