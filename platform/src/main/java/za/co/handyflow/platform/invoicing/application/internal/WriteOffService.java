package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.invoicing.InvoiceWriteOffRecoveredEvent;
import za.co.handyflow.platform.invoicing.InvoiceWriteOffReversedEvent;
import za.co.handyflow.platform.invoicing.InvoiceWrittenOffEvent;
import za.co.handyflow.platform.invoicing.WriteOffPeriodCheck;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceWriteOff;
import za.co.handyflow.platform.invoicing.domain.model.WriteOffSetting;
import za.co.handyflow.platform.invoicing.domain.repository.CreditNoteRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceWriteOffRepository;
import za.co.handyflow.platform.invoicing.domain.repository.WriteOffSettingRepository;
import za.co.handyflow.platform.invoicing.dto.WriteOffDtos;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bad-debt write-offs: asked for by one person, approved by another. The ledger side is posted by accounting from the events; this
 * class never posts. A write-off lowers what the invoice owes at once when it is approved, and can be undone only while its VAT
 * period is open. Money recovered later is recorded here and comes back to the ledger as income, with the VAT re-declared.
 */
@Service
@RequiredArgsConstructor
public class WriteOffService {

    private final InvoiceRepository invoiceRepo;
    private final InvoiceWriteOffRepository writeOffs;
    private final WriteOffSettingRepository settings;
    private final CreditNoteRepository creditNotes;
    private final VatSettingService vatSettings;
    private final AuditTrailFacade audit;
    private final ApplicationEventPublisher events;

    // Field-injected so the constructor stays small: the company's calendar and, when accounting is present, the VAT period check.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WriteOffPeriodCheck periodCheck;

    private LocalDate today(TenantId t) { return BusinessCalendar.todayOf(calendar, t); }

    private static HandyFlowException bad(String message, String code) { return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code); }

    // ── asking, deciding ──────────────────────────────────────────────────────

    @Transactional
    public WriteOffDtos.Response request(TenantId tenantId, UUID invoiceId, WriteOffDtos.RequestBody req, UUID by) {
        Invoice invoice = invoice(tenantId, invoiceId);
        boolean pending = writeOffs.findForInvoice(tenantId.getValue(), invoiceId).stream().anyMatch(w -> WriteOffRules.REQUESTED.equals(w.getStatus()));
        String problem = WriteOffRules.requestProblem(invoice.getStatus().name(), invoice.getBalanceDue(), req.amount(), req.reason(), pending);
        if (problem != null) throw bad(problem, "INVALID_WRITE_OFF");
        InvoiceWriteOff w = writeOffs.save(InvoiceWriteOff.request(tenantId.getValue(), invoiceId, writeOffs.maxSeq(invoiceId) + 1,
                req.amount().setScale(2, java.math.RoundingMode.HALF_UP), req.reason(), Boolean.TRUE.equals(req.debtSold()), by));
        audit.record(tenantId, "WRITE_OFF_REQUESTED", "INVOICE", invoiceId, null,
                Map.of("invoiceNumber", invoice.getInvoiceNumber(), "amount", w.getAmount().toPlainString(), "reason", w.getReason()));
        return view(w, invoice.getInvoiceNumber());
    }

    @Transactional
    public WriteOffDtos.Response approve(TenantId tenantId, UUID id, UUID approver) {
        InvoiceWriteOff w = owned(tenantId, id);
        String problem = WriteOffRules.approveProblem(w.getStatus(), w.getRequestedBy(), approver);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "WRITE_OFF_NOT_APPROVABLE");
        Invoice invoice = invoice(tenantId, w.getInvoiceId());
        if (w.getAmount().compareTo(invoice.getBalanceDue()) > 0)
            throw new HandyFlowException("The invoice's balance has changed since this was asked for: " + invoice.getBalanceDue().toPlainString()
                    + " is outstanding now. Reject this one and ask again", HttpStatus.CONFLICT, "WRITE_OFF_STALE");

        LocalDate on = today(tenantId);
        LocalDate issuedOn = invoice.getIssuedAt() == null ? null : invoice.getIssuedAt().atZone(BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate();
        WriteOffSetting s = settings.findById(tenantId.getValue()).orElseGet(() -> WriteOffSetting.of(tenantId.getValue()));
        boolean registeredOnIssue = vatSettings.treatment(tenantId, issuedOn == null ? on : issuedOn).registered();
        var relief = WriteOffRules.relief(registeredOnIssue, s.isVatPaymentsBasis(), invoice.getVatTotal() != null && invoice.getVatTotal().signum() > 0,
                w.isDebtSold(), issuedOn, on, s.getReliefYears());
        BigDecimal creditedTotal = BigDecimal.ZERO, creditedVat = BigDecimal.ZERO;
        for (var cn : creditNotes.findByInvoice(tenantId, invoice.getId())) {
            if (!"ISSUED".equals(cn.getStatus())) continue;
            creditedTotal = creditedTotal.add(cn.getTotal());
            creditedVat = creditedVat.add(cn.getVatTotal());
        }
        BigDecimal vat = relief.claim() ? WriteOffRules.vatPart(w.getAmount(), invoice.getTotal().subtract(creditedTotal), invoice.getVatTotal().subtract(creditedVat)) : BigDecimal.ZERO;
        w.approve(approver, on, relief.claim(), vat, relief.reason());
        writeOffs.save(w);
        invoice.applyWriteOff(w.getAmount());
        invoiceRepo.save(invoice);

        events.publishEvent(new InvoiceWrittenOffEvent(tenantId, invoice.getId(), invoice.getInvoiceNumber(), w.getId(), w.getSeq(),
                w.getAmount(), w.getVatAmount(), on, Instant.now()));
        audit.record(tenantId, "WRITE_OFF_APPROVED", "INVOICE", invoice.getId(), null,
                Map.of("invoiceNumber", invoice.getInvoiceNumber(), "amount", w.getAmount().toPlainString(), "vatRelief", w.getVatAmount().toPlainString(),
                        "reliefClaimed", String.valueOf(w.isReliefClaimed()), "requestedBy", String.valueOf(w.getRequestedBy())));
        return view(w, invoice.getInvoiceNumber());
    }

    @Transactional
    public WriteOffDtos.Response reject(TenantId tenantId, UUID id, UUID by, String note) {
        InvoiceWriteOff w = owned(tenantId, id);
        String problem = WriteOffRules.rejectProblem(w.getStatus(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "WRITE_OFF_NOT_REJECTABLE");
        w.reject(by, note);
        writeOffs.save(w);
        Invoice invoice = invoice(tenantId, w.getInvoiceId());
        audit.record(tenantId, "WRITE_OFF_REJECTED", "INVOICE", invoice.getId(), null, Map.of("invoiceNumber", invoice.getInvoiceNumber(), "note", w.getDecisionNote()));
        return view(w, invoice.getInvoiceNumber());
    }

    /** Undoes a mistaken write-off while its VAT period is open. After that, money recovered goes through {@link #recover}. */
    @Transactional
    public WriteOffDtos.Response reverse(TenantId tenantId, UUID id, UUID by, String note) {
        InvoiceWriteOff w = owned(tenantId, id);
        boolean open = periodCheck == null || w.getWrittenOffOn() == null || periodCheck.vatPeriodOpen(tenantId, w.getWrittenOffOn());
        String problem = WriteOffRules.reverseProblem(w.getStatus(), open, w.getRecovered());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "WRITE_OFF_NOT_REVERSIBLE");
        if (note == null || note.isBlank()) throw bad("Say why the write-off is being reversed", "INVALID_WRITE_OFF");
        Invoice invoice = invoice(tenantId, w.getInvoiceId());
        invoice.undoWriteOff(w.getAmount());
        invoiceRepo.save(invoice);
        w.reverse(by, note);
        writeOffs.save(w);
        events.publishEvent(new InvoiceWriteOffReversedEvent(tenantId, invoice.getId(), invoice.getInvoiceNumber(), w.getId(), w.getSeq(),
                w.getAmount(), w.getVatAmount(), today(tenantId), Instant.now()));
        audit.record(tenantId, "WRITE_OFF_REVERSED", "INVOICE", invoice.getId(), null,
                Map.of("invoiceNumber", invoice.getInvoiceNumber(), "amount", w.getAmount().toPlainString(), "note", w.getDecisionNote()));
        return view(w, invoice.getInvoiceNumber());
    }

    // ── recovery ──────────────────────────────────────────────────────────────

    /** Money received on a written-off invoice. It is shared over the approved write-offs oldest first; each part is income, with the VAT of it re-declared. */
    @Transactional
    public List<WriteOffDtos.Response> recover(TenantId tenantId, UUID invoiceId, WriteOffDtos.RecoveryBody req, UUID by) {
        Invoice invoice = invoice(tenantId, invoiceId);
        if (req.bankAccountId() == null) throw bad("Choose the bank account the money was paid into", "INVALID_RECOVERY");
        List<InvoiceWriteOff> approved = writeOffs.findForInvoice(tenantId.getValue(), invoiceId).stream().filter(w -> WriteOffRules.APPROVED.equals(w.getStatus())).toList();
        BigDecimal writtenOff = approved.stream().map(InvoiceWriteOff::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal recoveredSoFar = approved.stream().map(InvoiceWriteOff::getRecovered).reduce(BigDecimal.ZERO, BigDecimal::add);
        String problem = WriteOffRules.recoveryProblem(req.amount(), writtenOff, recoveredSoFar);
        if (problem != null) throw bad(problem, "INVALID_RECOVERY");
        LocalDate receivedOn = req.receivedOn() != null ? req.receivedOn() : today(tenantId);
        if (receivedOn.isAfter(today(tenantId))) throw bad("The date received cannot be in the future", "INVALID_RECOVERY");

        BigDecimal left = req.amount().setScale(2, java.math.RoundingMode.HALF_UP);
        List<WriteOffDtos.Response> out = new ArrayList<>();
        for (InvoiceWriteOff w : approved) {
            if (left.signum() <= 0) break;
            BigDecimal room = w.getAmount().subtract(w.getRecovered());
            BigDecimal take = left.min(room);
            if (take.signum() <= 0) continue;
            var r = WriteOffRules.recovery(take, w.getAmount(), w.getVatAmount(), w.getRecovered(), w.getRecoveredVat());
            w.recover(r.amount(), r.vat());
            writeOffs.save(w);
            invoice.recordWriteOffRecovery(r.amount());
            UUID recoveryId = UUID.randomUUID();
            events.publishEvent(new InvoiceWriteOffRecoveredEvent(tenantId, invoiceId, invoice.getInvoiceNumber(), w.getId(), recoveryId,
                    r.amount(), r.vat(), req.bankAccountId(), receivedOn, req.reference(), Instant.now()));
            audit.record(tenantId, "WRITE_OFF_RECOVERED", "INVOICE", invoiceId, null,
                    Map.of("invoiceNumber", invoice.getInvoiceNumber(), "amount", r.amount().toPlainString(), "vat", r.vat().toPlainString(), "recoveredBy", String.valueOf(by)));
            out.add(view(w, invoice.getInvoiceNumber()));
            left = left.subtract(take);
        }
        invoiceRepo.save(invoice);
        return out;
    }

    // ── reading, settings ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<WriteOffDtos.Response> list(TenantId tenantId, String status) {
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase(java.util.Locale.ROOT);
        List<InvoiceWriteOff> rows = writeOffs.findByStatus(tenantId.getValue(), s, org.springframework.data.domain.PageRequest.of(0, 200));
        Map<UUID, String> numbers = invoiceRepo.numbersOf(tenantId, rows.stream().map(InvoiceWriteOff::getInvoiceId).collect(java.util.stream.Collectors.toSet()));
        return rows.stream().map(w -> view(w, numbers.get(w.getInvoiceId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<WriteOffDtos.Response> forInvoice(TenantId tenantId, UUID invoiceId) {
        Invoice invoice = invoice(tenantId, invoiceId);
        return writeOffs.findForInvoice(tenantId.getValue(), invoiceId).stream().map(w -> view(w, invoice.getInvoiceNumber())).toList();
    }

    @Transactional(readOnly = true)
    public WriteOffDtos.Settings settings(TenantId tenantId) {
        WriteOffSetting s = settings.findById(tenantId.getValue()).orElseGet(() -> WriteOffSetting.of(tenantId.getValue()));
        return new WriteOffDtos.Settings(s.isVatPaymentsBasis(), s.getReliefYears());
    }

    @Transactional
    public WriteOffDtos.Settings setSettings(TenantId tenantId, WriteOffDtos.SettingsBody body, UUID by) {
        WriteOffSetting s = settings.findById(tenantId.getValue()).orElseGet(() -> WriteOffSetting.of(tenantId.getValue()));
        boolean basis = body.vatPaymentsBasis() != null ? body.vatPaymentsBasis() : s.isVatPaymentsBasis();
        int years = body.reliefYears() != null ? body.reliefYears() : s.getReliefYears();
        if (years < 1 || years > 10) throw bad("The claim time limit is between 1 and 10 years", "INVALID_SETTING");
        Map<String, Object> before = Map.of("vatPaymentsBasis", s.isVatPaymentsBasis(), "reliefYears", s.getReliefYears());
        s.set(basis, years, by);
        settings.save(s);
        audit.record(tenantId, "WRITE_OFF_SETTINGS_CHANGED", "WRITE_OFF_SETTINGS", tenantId.getValue(), before, Map.of("vatPaymentsBasis", basis, "reliefYears", years));
        return new WriteOffDtos.Settings(basis, years);
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private Invoice invoice(TenantId tenantId, UUID id) {
        return invoiceRepo.findActiveByIdWithLineItems(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Invoice", id.toString()));
    }

    private InvoiceWriteOff owned(TenantId tenantId, UUID id) {
        return writeOffs.findOwned(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("WriteOff", id.toString()));
    }

    private static WriteOffDtos.Response view(InvoiceWriteOff w, String invoiceNumber) {
        return new WriteOffDtos.Response(w.getId(), w.getInvoiceId(), invoiceNumber, w.getSeq(), w.getAmount(), w.getVatAmount(), w.isReliefClaimed(),
                w.getReliefNote(), w.isDebtSold(), w.getReason(), w.getStatus(), w.getRequestedBy(), w.getRequestedAt(), w.getDecidedBy(), w.getDecidedAt(),
                w.getDecisionNote(), w.getWrittenOffOn(), w.getRecovered(), w.getRecoveredVat());
    }
}
