package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.domain.model.*;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.domain.repository.RecurringScheduleRepository;
import za.co.handyflow.platform.invoicing.dto.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringScheduleService {

    // Hard invoice cap (see UsageCapFacade).
    private final za.co.handyflow.platform.usage.UsageCapFacade usageCap;
    private final RecurringInvoiceQueue delayQueue;

    @org.springframework.beans.factory.annotation.Value("${handyflow.invoicing.recurring-max-delay-days:7}")
    private int maxDelayDays;

    private final RecurringScheduleRepository scheduleRepo;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final InvoiceRepository invoiceRepo;
    private final CrmFacade crmFacade;
    private final InvoiceNumberGenerator     invoiceNumberGenerator;
    private final InvoiceQueryService invoiceQueryService;
    // FIXED: this field was referenced in logCycleHours() below but never
    // declared — @RequiredArgsConstructor can only inject fields that exist
    // on the class, so the reference to paymentTermsResolver.resolveDueDate(...)
    // failed to compile with "cannot resolve symbol". Adding the field is the
    // whole fix; Spring wires it automatically since InvoicePaymentTermsResolver
    // is already a @Component in the same package.
    private final InvoicePaymentTermsResolver paymentTermsResolver;
    // FIX (VAT sweep, module 2): replaces two independent
    // new BigDecimal("15.00") fallbacks below.
    private final VatRateProvider vatRateProvider;

// ── Queries ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<RecurringScheduleResponse> getSchedules(TenantId tenantId, Pageable pageable) {
        return scheduleRepo.findAllActive(tenantId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public RecurringScheduleResponse getSchedule(TenantId tenantId, UUID id) {
        return scheduleRepo.findActiveById(tenantId, id)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("RecurringSchedule", id.toString()));
    }

    /** Recurring invoices held back by the hard invoice cap (waiting, and issued in the last 30 days), oldest first. */
    @Transactional(readOnly = true)
    public DelayedRecurringInvoices delayedInvoices(TenantId tenantId) {
        var rows = delayQueue.list(tenantId, today(tenantId), maxDelayDays);
        return new DelayedRecurringInvoices(maxDelayDays, rows.stream().filter(r -> "QUEUED".equals(r.entry().status())).count(),
                rows.stream().filter(RecurringInvoiceQueue.View::overdue).count(), rows);
    }

    public record DelayedRecurringInvoices(int maxDelayDays, long waiting, long overdue, java.util.List<RecurringInvoiceQueue.View> items) {}

    // ── Commands ──────────────────────────────────────────────────────────────

    @Transactional
    public RecurringScheduleResponse createSchedule(TenantId tenantId,
                                                    CreateRecurringScheduleRequest req) {
        boolean hasCustomer = req.customerId() != null;
        boolean hasWalkin   = req.walkinClientName() != null && !req.walkinClientName().isBlank();

        if (!hasCustomer && !hasWalkin) {
            throw new IllegalArgumentException(
                    "Either a customer or a walk-in client name must be provided");
        }
        if (hasCustomer && !crmFacade.customerExists(tenantId, req.customerId())) {
            throw new ResourceNotFoundException("Customer", req.customerId().toString());
        }
        if (hasCustomer) za.co.handyflow.platform.crm.CustomerGate.requireNotBlocked(crmFacade, tenantId, req.customerId());

        RecurringFrequency freq;
        try {
            freq = RecurringFrequency.valueOf(req.frequency().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid frequency: " + req.frequency());
        }

        if (freq == RecurringFrequency.CUSTOM && req.customIntervalDays() == null) {
            throw new IllegalArgumentException("customIntervalDays is required for CUSTOM frequency");
        }

        var schedule = RecurringSchedule.create(
                tenantId,
                req.customerId(),
                req.title(),
                req.notes(),
                freq,
                req.frequencyDay(),
                req.customIntervalDays(),
                req.startDate(),
                req.endDate(),
                req.walkinClientName(),
                req.walkinClientEmail(),
                req.walkinClientPhone()
        );
        schedule.changeReviewBeforeIssue(Boolean.TRUE.equals(req.reviewBeforeIssue()));

        scheduleRepo.save(schedule);
        log.info("Created recurring schedule={} tenant={} freq={}", schedule.getId(), tenantId, freq);
        return toResponse(schedule);
    }

    @Transactional
    public RecurringScheduleResponse addLineItem(TenantId tenantId, UUID scheduleId,
                                                 AddLineItemRequest req) {
        var schedule = findActive(tenantId, scheduleId);

        BigDecimal vatRate = lineVatRate(tenantId, req);

        var li = RecurringLineItem.create(
                schedule, tenantId,
                req.catalogueItemId(), req.description(),
                req.unit(), req.quantity(), req.unitPrice(), vatRate,
                schedule.getLineItems().size()
        );

        schedule.addLineItem(li);
        scheduleRepo.save(schedule);
        return toResponse(schedule);
    }

    /** Changes the title, notes, end date and walk-in details of a running schedule. Invoices already created are not touched. */
    @Transactional
    public RecurringScheduleResponse updateSchedule(TenantId tenantId, UUID id, UpdateRecurringScheduleRequest req) {
        var schedule = findActive(tenantId, id);
        refuse(RecurringEditRules.statusProblem(schedule.getStatus().name()));
        refuse(RecurringEditRules.detailsProblem(req.title(), schedule.getStartDate(), req.endDate(), schedule.getCustomerId() != null,
                req.walkinClientName(), req.walkinClientEmail()));
        schedule.updateDetails(req.title(), req.notes(), req.endDate(), req.walkinClientName(), req.walkinClientEmail(), req.walkinClientPhone());
        if (req.reviewBeforeIssue() != null) schedule.changeReviewBeforeIssue(req.reviewBeforeIssue());
        scheduleRepo.save(schedule);
        log.info("Updated recurring schedule={}", id);
        return toResponse(schedule);
    }

    /** Changes one line's wording, quantity or price. Future invoices carry it; invoices already created do not change. */
    @Transactional
    public RecurringScheduleResponse updateLineItem(TenantId tenantId, UUID scheduleId, UUID lineId, AddLineItemRequest req) {
        var schedule = findActive(tenantId, scheduleId);
        refuse(RecurringEditRules.statusProblem(schedule.getStatus().name()));
        refuse(RecurringEditRules.lineEditProblem(schedule.isVariableHours()));
        refuse(RecurringEditRules.lineProblem(req.description(), req.unit(), req.quantity(), req.unitPrice()));
        var line = schedule.findLine(lineId).orElseThrow(() -> new ResourceNotFoundException("RecurringLineItem", lineId.toString()));
        line.change(req.description(), req.unit(), req.quantity(), req.unitPrice(), lineVatRate(tenantId, req));
        scheduleRepo.save(schedule);
        log.info("Updated line={} of recurring schedule={}", lineId, scheduleId);
        return toResponse(schedule);
    }

    @Transactional
    public RecurringScheduleResponse removeLineItem(TenantId tenantId, UUID scheduleId, UUID lineId) {
        var schedule = findActive(tenantId, scheduleId);
        refuse(RecurringEditRules.statusProblem(schedule.getStatus().name()));
        refuse(RecurringEditRules.lineEditProblem(schedule.isVariableHours()));
        refuse(RecurringEditRules.removeProblem(schedule.getLineItems().size()));
        if (!schedule.removeLineItem(lineId)) throw new ResourceNotFoundException("RecurringLineItem", lineId.toString());
        scheduleRepo.save(schedule);
        log.info("Removed line={} from recurring schedule={}", lineId, scheduleId);
        return toResponse(schedule);
    }

    private static void refuse(String problem) {
        if (problem != null) throw new IllegalArgumentException(problem);
    }

    @Transactional
    public RecurringScheduleResponse pauseSchedule(TenantId tenantId, UUID id) {
        var schedule = findActive(tenantId, id);
        schedule.pause();
        scheduleRepo.save(schedule);
        log.info("Paused recurring schedule={}", id);
        return toResponse(schedule);
    }

    @Transactional
    public RecurringScheduleResponse resumeSchedule(TenantId tenantId, UUID id) {
        var schedule = findActive(tenantId, id);
        schedule.resume();
        scheduleRepo.save(schedule);
        log.info("Resumed recurring schedule={}", id);
        return toResponse(schedule);
    }

    @Transactional
    public void cancelSchedule(TenantId tenantId, UUID id) {
        var schedule = findActive(tenantId, id);
        schedule.cancel();
        scheduleRepo.save(schedule);
        log.info("Cancelled recurring schedule={}", id);
    }

    // ── Internal helper used by InvoicingScheduler ────────────────────────────

    /** Called by the scheduler — not exposed over HTTP. */
    RecurringSchedule load(UUID id) {
        return scheduleRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("RecurringSchedule", id.toString()));
    }

    void save(RecurringSchedule s) { scheduleRepo.save(s); }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private RecurringScheduleResponse toResponse(RecurringSchedule s) {
        var lineItems = s.getLineItems().stream()
                .map(li -> new LineItemResponse(
                        li.getId(), li.getCatalogueItemId(),
                        li.getDescription(), li.getUnit(),
                        li.getQuantity(), li.getUnitPrice(),
                        li.getVatRate(), li.getLineTotal(), li.getVatAmount()
                )).toList();

        return new RecurringScheduleResponse(
                // ── core (21 existing fields) ──────────────────────────────
                s.getId(),
                s.getTitle(),
                s.getNotes(),
                s.getStatus().name(),
                s.getFrequency().name(),
                s.getFrequencyDay(),
                s.getCustomIntervalDays(),
                s.getCustomerId(),
                s.getStartDate(),
                s.getEndDate(),
                s.getNextRunAt(),
                s.getLastRunAt(),
                s.getSubtotal(),
                s.getVatTotal(),
                s.getTotal(),
                s.getCurrency(),
                lineItems,
                s.getCreatedAt(),
                s.getWalkinClientName(),
                s.getWalkinClientEmail(),
                s.getWalkinClientPhone(),
                // ── variable-hours contract fields (9 new fields) ──────────
                s.isVariableHours(),
                s.getRatePerHour(),
                s.getMinimumHoursPerCycle(),
                s.getHoursVatRate(),
                s.getContractStartDate(),
                s.getContractEndDate(),
                s.getContractedTotalHours(),
                s.getTotalHoursBilled() != null ? s.getTotalHoursBilled() : java.math.BigDecimal.ZERO,
                s.remainingCycles(),
                s.isReviewBeforeIssue(),
                s.getEscalationPercent(),
                s.getNextEscalationOn()
        );
    }

    @Transactional
    public RecurringScheduleResponse createVariableHoursContract(
            TenantId tenantId,
            CreateVariableHoursContractRequest req) {

        boolean hasCustomer = req.customerId() != null;
        boolean hasWalkin   = req.walkinClientName() != null && !req.walkinClientName().isBlank();
        if (!hasCustomer && !hasWalkin)
            throw new IllegalArgumentException("Customer or walk-in name required");
        if (hasCustomer && !crmFacade.customerExists(tenantId, req.customerId()))
            throw new ResourceNotFoundException("Customer", req.customerId().toString());

        RecurringFrequency freq;
        try { freq = RecurringFrequency.valueOf(req.frequency().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Invalid frequency: " + req.frequency()); }

        var schedule = RecurringSchedule.createVariableHoursContract(
                tenantId, req.customerId(), req.title(), req.notes(),
                freq,
                req.ratePerHour(),
                req.minimumHoursPerCycle(),
                // FIX (VAT sweep, module 2): req.hoursVatRate() is
                // genuinely nullable ("defaults to 15 if null", per that
                // DTO's own comment) and was falling straight through
                // unresolved to RecurringSchedule's hardcoded fallback —
                // a live, reachable gap, same shape as the earlier
                // PosPurchaseOrderItem/CreditNote findings. Resolved here.
                hoursVatRate(tenantId, req),
                req.contractStartDate(),
                req.contractEndDate(),
                req.contractedTotalHours(),
                req.walkinClientName(),
                req.walkinClientEmail(),
                req.walkinClientPhone()
        );

        scheduleRepo.save(schedule);
        log.info("Created variable-hours contract={} tenant={} rate={}/hr minHrs={}",
                schedule.getId(), tenantId, req.ratePerHour(), req.minimumHoursPerCycle());
        return toResponse(schedule);
    }

    /**
     * Operator logs actual hours for the current cycle.
     * If actualHours < minimumHoursPerCycle, the minimum is billed.
     * Generates and auto-issues an invoice from the logged hours.
     */
    @Transactional
    public InvoiceResponse logCycleHours(TenantId tenantId, UUID scheduleId,
                                         LogCycleHoursRequest req) {
        var schedule = findActive(tenantId, scheduleId);

        if (!schedule.isVariableHours()) {
            throw new IllegalStateException(
                    "This schedule uses fixed line items. Use the standard invoice flow.");
        }

        usageCap.requireCapacity(tenantId);   // hard invoice cap: nothing is created, so the hours can be logged again later
        BigDecimal billed    = schedule.resolveBillableHours(req.actualHours());
        boolean    minimised = billed.compareTo(req.actualHours()) > 0;

        // Build the line description
        String description = schedule.getTitle()
                + " — " + req.periodLabel()
                + " (" + req.actualHours().stripTrailingZeros().toPlainString() + "h worked"
                + (minimised ? ", " + billed.stripTrailingZeros().toPlainString() + "h billed — minimum applied)" : ")");

        String invoiceNumber = invoiceNumberGenerator.next(tenantId);

        BigDecimal lineTotal = billed.multiply(schedule.getRatePerHour())
                .setScale(2, java.math.RoundingMode.HALF_UP);
        // The rate in force today for this company (not the platform default), re-rated like any stored schedule rate.
        LocalDate issueDay = today(tenantId);
        BigDecimal vatRate   = vatRerate == null
                ? (schedule.getHoursVatRate() != null ? schedule.getHoursVatRate() : vatRateProvider.ratePercent())
                : schedule.getHoursVatRate() != null
                        ? vatRerate.rate(tenantId, schedule.getHoursVatRate(), schedule.getCreatedAt(), issueDay)
                        : vatRerate.standardRate(tenantId, issueDay);
        BigDecimal vatAmount = lineTotal.multiply(vatRate)
                .divide(new BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal total     = lineTotal.add(vatAmount);

        var invoice = Invoice.createFromSchedule(
                tenantId, schedule.getCustomerId(), schedule.getId(),
                invoiceNumber, schedule.getTitle(),
                lineTotal, vatAmount, total,
                schedule.getWalkinClientName(),
                schedule.getWalkinClientEmail(),
                schedule.getWalkinClientPhone()
        );

        var li = InvoiceLineItem.create(
                invoice, tenantId, null,
                description, "hours",
                billed, schedule.getRatePerHour(), vatRate, 0
        );
        invoice.addLineItem(li);
        invoice.recalculateTotals();

        // Add operator notes as a second line if provided
        if (req.operatorNotes() != null && !req.operatorNotes().isBlank()) {
            var noteLine = InvoiceLineItem.create(
                    invoice, tenantId, null,
                    "Notes: " + req.operatorNotes(),
                    "—", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 1
            );
            invoice.addLineItem(noteLine);
        }

        invoiceRepo.save(invoice);
        // FIXED: was invoice.markIssued() (no-arg) — that overload no longer
        // exists now that markIssued requires a due date (see
        // InvoicePaymentTermsResolver). Every other invoice-issuing path
        // (InvoiceService, InvoicingScheduler) already resolves the due date
        // through the tenant's payment terms; this path needed the same fix.
        LocalDate dueDate = paymentTermsResolver.resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId));
        invoice.markIssued(dueDate);
        // INV-01: this path used to issue the invoice without telling the ledger. The posting is once per invoice, so
        // it is safe if anything else also announces it.
        eventPublisher.publishEvent(za.co.handyflow.platform.invoicing.InvoiceIssuedEvent.of(
                tenantId, invoice.getId(), invoice.getInvoiceNumber(), invoice.getCustomerId(),
                invoice.getSubtotal(), invoice.getVatTotal(), invoice.getTotal()));
        if (schedule.getCustomerId() != null) {
            // On the customer's timeline. A timeline failure must not fail the invoice.
            try {
                crmFacade.notifyInvoiceLinked(tenantId, schedule.getCustomerId(), invoice.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record invoice={} on the customer timeline: {}", invoiceNumber, e.getMessage());
            }
        }

        // Update schedule state
        schedule.accumulateHours(billed);
        schedule.markRan(java.time.Instant.now());
        scheduleRepo.save(schedule);

        log.info("Logged {}h (billed {}h) for schedule={} invoice={} period={}",
                req.actualHours(), billed, scheduleId, invoiceNumber, req.periodLabel());

        if (minimised) {
            log.warn("Minimum hours applied: worked={} billed={} minimum={}",
                    req.actualHours(), billed, schedule.getMinimumHoursPerCycle());
        }

        return invoiceQueryService.getInvoice(tenantId, invoice.getId());
    }

    /** The company's calendar; field-injected so the constructor stays as it was (absent only in a hand-built service). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    /** The company's business day today, never the server's. */
    private LocalDate today(TenantId tenantId) {
        return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId);
    }

    /** Field-injected so the constructor stays as it was; absent only in a hand-built service (tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DocumentVatPolicy vatPolicy;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private VatRerate vatRerate;

    /** The company's VAT status decides the rate of a line, not the request. Without the policy (hand-built service) the old rule. */
    private BigDecimal lineVatRate(TenantId tenantId, za.co.handyflow.platform.invoicing.dto.AddLineItemRequest req) {
        if (vatPolicy == null) return req.vatRate() != null ? req.vatRate() : vatRateProvider.ratePercent();
        return vatPolicy.rateFor(tenantId, req);
    }

    /** The hourly rate of a variable-hours contract, resolved the same way. */
    private BigDecimal hoursVatRate(TenantId tenantId, CreateVariableHoursContractRequest req) {
        if (vatPolicy == null) return req.hoursVatRate() != null ? req.hoursVatRate() : vatRateProvider.ratePercent();
        return vatPolicy.rateFor(tenantId, new za.co.handyflow.platform.invoicing.dto.AddLineItemRequest(
                null, "Hours", "hours", java.math.BigDecimal.ONE, req.ratePerHour(), req.hoursVatRate()));
    }

    private RecurringSchedule findActive(TenantId tenantId, UUID id) {
        return scheduleRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("RecurringSchedule", id.toString()));
    }
}