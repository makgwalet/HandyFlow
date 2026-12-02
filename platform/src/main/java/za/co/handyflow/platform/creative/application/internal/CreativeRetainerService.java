package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreRetainer;
import za.co.handyflow.platform.creative.domain.model.CreRetainerPeriod;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerPeriodRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.creative.dto.RetainerRequest;
import za.co.handyflow.platform.creative.dto.RetainerResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Retainers: a monthly fee with included hours, usage from time logged on linked jobs, and one draft invoice per month through Invoicing. */
@Service
@RequiredArgsConstructor
public class CreativeRetainerService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final CreRetainerRepository retainerRepo;
    private final CreRetainerPeriodRepository periodRepo;
    private final CreJobRepository jobRepo;
    private final CreTimeEntryRepository timeRepo;
    private final InvoicingFacade invoicing;
    private final AuditTrailFacade auditTrail;

    @Autowired(required = false)
    private CrmFacade crm;

    @Transactional(readOnly = true)
    public List<RetainerResponse> list(TenantId tenantId) {
        LocalDate today = today();
        return retainerRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(r -> toResponse(r, today, false, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public RetainerResponse get(TenantId tenantId, UUID id) {
        return toResponse(find(tenantId, id), today(), true, null);
    }

    @Transactional
    public RetainerResponse create(TenantId tenantId, RetainerRequest req, UUID userId) {
        if (req.customerId() == null) {
            throw new HandyFlowException("Choose the customer this retainer is for.", HttpStatus.BAD_REQUEST, "CREATIVE_RETAINER_NO_CUSTOMER");
        }
        String clientName = customerName(tenantId, req.customerId());
        LocalDate start = req.startDate() != null ? req.startDate() : today();
        checkDates(start, req.endDate());
        CreRetainer r = CreRetainer.create(tenantId, req.customerId(), clientName, req.title().trim(), req.monthlyFee(), req.includedHours(), req.overageRate(),
                start, req.endDate(), blankToNull(req.notes()), userId);
        retainerRepo.save(r);
        auditTrail.record(tenantId, "CREATIVE_RETAINER_CREATED", "CREATIVE_RETAINER", r.getId(), null, Map.of("title", r.getTitle(), "fee", r.getMonthlyFee().toPlainString()));
        return toResponse(r, today(), true, null);
    }

    @Transactional
    public RetainerResponse update(TenantId tenantId, UUID id, RetainerRequest req) {
        CreRetainer r = find(tenantId, id);
        List<String> clear = req.clearFields() == null ? List.of() : req.clearFields();
        BigDecimal included = clear.contains("includedHours") ? null : req.includedHours() != null ? req.includedHours() : r.getIncludedHours();
        BigDecimal rate = clear.contains("overageRate") ? null : req.overageRate() != null ? req.overageRate() : r.getOverageRate();
        LocalDate end = clear.contains("endDate") ? null : req.endDate() != null ? req.endDate() : r.getEndDate();
        checkDates(r.getStartDate(), end);
        r.update(req.title().trim(), req.monthlyFee(), included, rate, end, req.notes() != null ? blankToNull(req.notes()) : r.getNotes());
        retainerRepo.save(r);
        auditTrail.record(tenantId, "CREATIVE_RETAINER_UPDATED", "CREATIVE_RETAINER", id, null, Map.of("title", r.getTitle(), "fee", r.getMonthlyFee().toPlainString()));
        return toResponse(r, today(), true, null);
    }

    @Transactional
    public RetainerResponse linkJob(TenantId tenantId, UUID id, UUID jobId) {
        CreRetainer r = find(tenantId, id);
        CreJob job = findJob(tenantId, jobId);
        if (job.getCustomerId() == null || !job.getCustomerId().equals(r.getCustomerId())) {
            throw new HandyFlowException("Only jobs for " + r.getClientName() + " can be part of this retainer. Link the job to that customer first.",
                    HttpStatus.CONFLICT, "CREATIVE_RETAINER_CUSTOMER_MISMATCH");
        }
        if (job.getRetainerId() != null && !job.getRetainerId().equals(id)) {
            throw new HandyFlowException("This job is already part of another retainer. Remove it from there first.", HttpStatus.CONFLICT, "CREATIVE_RETAINER_JOB_TAKEN");
        }
        job.setRetainerId(id);
        jobRepo.save(job);
        auditTrail.record(tenantId, "CREATIVE_RETAINER_JOB_LINKED", "CREATIVE_RETAINER", id, null, Map.of("jobId", jobId.toString()));
        return toResponse(r, today(), true, null);
    }

    @Transactional
    public RetainerResponse unlinkJob(TenantId tenantId, UUID id, UUID jobId) {
        CreRetainer r = find(tenantId, id);
        CreJob job = findJob(tenantId, jobId);
        if (id.equals(job.getRetainerId())) {
            job.setRetainerId(null);
            jobRepo.save(job);
            auditTrail.record(tenantId, "CREATIVE_RETAINER_JOB_UNLINKED", "CREATIVE_RETAINER", id, null, Map.of("jobId", jobId.toString()));
        }
        return toResponse(r, today(), true, null);
    }

    /**
     * Raises a DRAFT invoice in Invoicing for one finished month: the fee, plus any hours beyond the included hours at the overage rate. Nothing is issued
     * here. A month can be invoiced once; the figures are kept so the month is a record. The invoice and the record are saved together or not at all.
     */
    @Transactional
    public RetainerResponse bill(TenantId tenantId, UUID id, String periodText, UUID userId) {
        CreRetainer r = find(tenantId, id);
        LocalDate period = CreRetainerRules.parsePeriod(periodText);
        if (period == null) {
            throw new HandyFlowException("Give the month as year and month, for example 2026-11.", HttpStatus.BAD_REQUEST, "CREATIVE_RETAINER_PERIOD_INVALID");
        }
        if (!CreRetainerRules.inTerm(period, r.getStartDate(), r.getEndDate())) {
            throw new HandyFlowException("That month is outside this retainer.", HttpStatus.BAD_REQUEST, "CREATIVE_RETAINER_PERIOD_OUTSIDE");
        }
        if (!CreRetainerRules.closed(period, today())) {
            throw new HandyFlowException(CreRetainerRules.label(period) + " has not ended yet. Invoice it once the month is over so all the hours are in.",
                    HttpStatus.CONFLICT, "CREATIVE_RETAINER_PERIOD_OPEN");
        }
        if (periodRepo.findByRetainerIdAndPeriod(id, period).isPresent()) {
            throw new HandyFlowException(CreRetainerRules.label(period) + " has already been invoiced.", HttpStatus.CONFLICT, "CREATIVE_RETAINER_PERIOD_BILLED");
        }

        BigDecimal used = hours(tenantId, id, period);
        BigDecimal overHours = CreRetainerRules.overageHours(r.getIncludedHours(), used);
        BigDecimal overAmount = CreRetainerRules.overageAmount(overHours, r.getOverageRate());
        BigDecimal vat = vatRate(tenantId, period.plusMonths(1).minusDays(1));

        List<InvoicingFacade.DraftInvoiceLine> lines = new ArrayList<>();
        lines.add(new InvoicingFacade.DraftInvoiceLine(r.getTitle() + " — retainer for " + CreRetainerRules.label(period), "month", BigDecimal.ONE, r.getMonthlyFee(), vat));
        if (overAmount.signum() > 0) {
            lines.add(new InvoicingFacade.DraftInvoiceLine("Additional hours beyond the " + r.getIncludedHours().stripTrailingZeros().toPlainString() + " included, "
                    + CreRetainerRules.label(period), "hour", overHours, r.getOverageRate(), vat));
        }
        InvoicingFacade.DraftInvoiceResult invoice;
        try {
            invoice = invoicing.createDraftInvoice(tenantId, new InvoicingFacade.DraftInvoice(r.getCustomerId(), r.getTitle() + " — " + CreRetainerRules.label(period),
                    "Retainer invoice for " + CreRetainerRules.label(period) + ".", null, lines));
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "CREATIVE_RETAINER_INVOICE_FAILED");
        }
        try {
            periodRepo.saveAndFlush(CreRetainerPeriod.create(tenantId, id, period, r.getMonthlyFee(), r.getIncludedHours(), used, overHours, overAmount,
                    invoice.id(), invoice.invoiceNumber(), userId));
        } catch (DataIntegrityViolationException e) {
            throw new HandyFlowException(CreRetainerRules.label(period) + " has already been invoiced.", HttpStatus.CONFLICT, "CREATIVE_RETAINER_PERIOD_BILLED");
        }
        auditTrail.record(tenantId, "CREATIVE_RETAINER_BILLED", "CREATIVE_RETAINER", id, null,
                Map.of("period", CreRetainerRules.periodKey(period), "invoice", String.valueOf(invoice.invoiceNumber()), "overage", overAmount.toPlainString()));
        return toResponse(r, today(), true, null);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private RetainerResponse toResponse(CreRetainer r, LocalDate today, boolean detail, List<RetainerResponse.LinkedJob> noJobs) {
        Map<LocalDate, CreRetainerPeriod> billed = new java.util.HashMap<>();
        for (CreRetainerPeriod p : periodRepo.findByRetainerIdOrderByPeriodDesc(r.getId())) billed.put(p.getPeriod(), p);
        LocalDate thisMonthStart = CreRetainerRules.monthStart(today);
        RetainerResponse.Month thisMonth = month(r, thisMonthStart, today, billed.get(thisMonthStart));
        List<RetainerResponse.Month> months = List.of();
        List<RetainerResponse.LinkedJob> jobs = noJobs;
        if (detail) {
            months = CreRetainerRules.months(r.getStartDate(), r.getEndDate(), today).stream().map(m -> month(r, m, today, billed.get(m))).toList();
            jobs = jobRepo.findByTenantIdAndRetainerIdAndDeletedAtIsNull(r.getTenantId(), r.getId()).stream()
                    .map(j -> new RetainerResponse.LinkedJob(j.getId(), j.getTitle(), j.getStatus())).toList();
        }
        return new RetainerResponse(r.getId(), r.getCustomerId(), r.getClientName(), r.getTitle(), r.getMonthlyFee(), r.getIncludedHours(), r.getOverageRate(),
                r.getStartDate(), r.getEndDate(), CreRetainerRules.state(r.getEndDate(), today), r.getNotes(), thisMonth, months, jobs);
    }

    private RetainerResponse.Month month(CreRetainer r, LocalDate period, LocalDate today, CreRetainerPeriod billed) {
        boolean closed = CreRetainerRules.closed(period, today);
        if (billed != null) {
            return new RetainerResponse.Month(CreRetainerRules.periodKey(period), CreRetainerRules.label(period), billed.getFee(), billed.getIncludedHours(), billed.getHoursUsed(),
                    billed.getOverageHours(), billed.getOverageAmount(), false, closed, true, billed.getInvoiceId(), billed.getInvoiceNumber(), false);
        }
        BigDecimal used = hours(r.getTenantId(), r.getId(), period);
        BigDecimal over = CreRetainerRules.overageHours(r.getIncludedHours(), used);
        boolean inTerm = CreRetainerRules.inTerm(period, r.getStartDate(), r.getEndDate());
        return new RetainerResponse.Month(CreRetainerRules.periodKey(period), CreRetainerRules.label(period), r.getMonthlyFee(), r.getIncludedHours(), used, over,
                CreRetainerRules.overageAmount(over, r.getOverageRate()), CreRetainerRules.overageUnpriced(over, r.getOverageRate()), closed, false, null, null, closed && inTerm);
    }

    private BigDecimal hours(TenantId tenantId, UUID retainerId, LocalDate period) {
        BigDecimal h = timeRepo.hoursForRetainer(tenantId, retainerId, period, period.plusMonths(1));
        return h == null ? BigDecimal.ZERO : h;
    }

    private BigDecimal vatRate(TenantId tenantId, LocalDate on) {
        InvoicingFacade.VatTreatment t = invoicing.vatTreatment(tenantId, on);
        return t == null || t.ratePercent() == null ? BigDecimal.ZERO : t.ratePercent();
    }

    private String customerName(TenantId tenantId, UUID customerId) {
        if (crm == null) {
            throw new HandyFlowException("Customers are not available right now.", HttpStatus.SERVICE_UNAVAILABLE, "CREATIVE_CRM_UNAVAILABLE");
        }
        return crm.findCustomerById(tenantId, customerId).map(CustomerSummary::name)
                .orElseThrow(() -> new HandyFlowException("That customer was not found.", HttpStatus.BAD_REQUEST, "CREATIVE_CUSTOMER_NOT_FOUND"));
    }

    private static void checkDates(LocalDate start, LocalDate end) {
        if (end != null && end.isBefore(start)) {
            throw new HandyFlowException("The end date cannot be before the start date.", HttpStatus.BAD_REQUEST, "CREATIVE_RETAINER_DATES");
        }
    }

    private CreRetainer find(TenantId tenantId, UUID id) {
        return retainerRepo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Retainer", id.toString()));
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static LocalDate today() { return LocalDate.now(SAST); }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
