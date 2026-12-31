package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClient;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempAssignment;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTempRules;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimesheet;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyTempAssignmentRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyTimesheetRepository;
import za.co.handyflow.platform.recruitmentagency.dto.AgencyInvoiceResponse;
import za.co.handyflow.platform.recruitmentagency.dto.TempDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Temp assignments, weekly timesheets and their approval. Invoicing from approved hours is a separate step. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyTempService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final RecAgencyTempAssignmentRepository assignments;
    private final RecAgencyTimesheetRepository timesheets;
    private final RecAgencyClientRepository clients;
    private final RecAgencyCandidateRepository candidates;
    private final RecruitmentAgencyService agencyService;

    // ── Assignments ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AssignmentResponse> list(TenantId tenantId, String status) {
        String s = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!s.isEmpty() && !s.equals("ACTIVE") && !s.equals("ENDED")) throw new IllegalArgumentException("Status must be ACTIVE or ENDED");
        List<RecAgencyTempAssignment> rows = assignments.findForTenant(tenantId.getValue(), s);
        Names names = namesFor(tenantId.getValue());
        return rows.stream().map(a -> toResponse(a, names)).toList();
    }

    @Transactional(readOnly = true)
    public AssignmentResponse get(TenantId tenantId, UUID id) {
        return toResponse(find(tenantId, id), namesFor(tenantId.getValue()));
    }

    @Transactional
    public AssignmentResponse create(TenantId tenantId, AssignmentRequest req, String userName) {
        UUID tenant = tenantId.getValue();
        if (req.clientId() == null || req.candidateId() == null) throw new IllegalArgumentException("Choose a client and a candidate");
        clients.findActiveById(tenant, req.clientId()).orElseThrow(() -> new ResourceNotFoundException("AgencyClient", req.clientId().toString()));
        RecAgencyCandidate candidate = candidates.findByTenantAndId(tenant, req.candidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", req.candidateId().toString()));
        if ("ERASED".equals(candidate.getStatus())) throw new IllegalArgumentException("This candidate's record has been erased");
        if ("DO_NOT_CONTACT".equals(candidate.getStatus())) throw new IllegalArgumentException("This candidate is marked do-not-contact");

        RecAgencyTempAssignment a = RecAgencyTempAssignment.create(tenant, req.clientId(), req.candidateId(), req.roleTitle(), req.startDate(),
                req.endDate(), termsOf(req), req.notes(), userName);
        checkNoOverlap(tenant, a, null);
        assignments.save(a);
        return toResponse(a, namesFor(tenant));
    }

    @Transactional
    public AssignmentResponse update(TenantId tenantId, UUID id, AssignmentRequest req) {
        RecAgencyTempAssignment a = find(tenantId, id);
        if (!a.isActive()) throw new IllegalStateException("This assignment has ended and can no longer be changed");
        a.setTerms(req.roleTitle(), req.startDate(), req.endDate(), termsOf(req), req.notes());
        checkNoOverlap(tenantId.getValue(), a, a.getId());
        // dates may not move past hours already captured
        for (RecAgencyTimesheet t : timesheets.findForAssignment(tenantId.getValue(), id)) {
            LocalDate out = RecAgencyTempRules.firstDayOutside(t.getWeekStart(), t.hours(), a.getStartDate(), a.getEndDate());
            if (out != null) throw new IllegalArgumentException("There are hours captured on " + out + ", which would fall outside the new dates");
        }
        assignments.save(a);
        return toResponse(a, namesFor(tenantId.getValue()));
    }

    @Transactional
    public AssignmentResponse end(TenantId tenantId, UUID id, LocalDate endDate) {
        RecAgencyTempAssignment a = find(tenantId, id);
        LocalDate on = endDate != null ? endDate : LocalDate.now(SAST);
        a.end(on);
        for (RecAgencyTimesheet t : timesheets.findForAssignment(tenantId.getValue(), id)) {
            LocalDate out = RecAgencyTempRules.firstDayOutside(t.getWeekStart(), t.hours(), a.getStartDate(), on);
            if (out != null) throw new IllegalArgumentException("There are hours captured on " + out + ", after that end date");
        }
        assignments.save(a);
        return toResponse(a, namesFor(tenantId.getValue()));
    }

    // ── Timesheets ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TimesheetResponse> timesheetsFor(TenantId tenantId, UUID assignmentId) {
        RecAgencyTempAssignment a = find(tenantId, assignmentId);
        return timesheets.findForAssignment(tenantId.getValue(), assignmentId).stream().map(t -> toResponse(t, a)).toList();
    }

    /** Saves the hours for the week that contains {@code weekStart} (it must be a Monday). Creates the week the first time. */
    @Transactional
    public TimesheetResponse saveHours(TenantId tenantId, UUID assignmentId, LocalDate weekStart, TimesheetRequest req) {
        RecAgencyTempAssignment a = find(tenantId, assignmentId);
        checkMonday(weekStart);
        if (weekStart.isAfter(LocalDate.now(SAST))) throw new IllegalArgumentException("That week has not started yet");
        if (req == null) throw new IllegalArgumentException("Hours are required");
        RecAgencyTempRules.checkHours(req.hours());
        LocalDate out = RecAgencyTempRules.firstDayOutside(weekStart, req.hours(), a.getStartDate(), a.getEndDate());
        if (out != null) throw new IllegalArgumentException("Hours on " + out + " fall outside this assignment's dates");
        RecAgencyTimesheet t = timesheets.findByWeek(tenantId.getValue(), assignmentId, weekStart)
                .orElseGet(() -> RecAgencyTimesheet.start(tenantId.getValue(), assignmentId, weekStart));
        t.saveHours(req.hours(), req.notes(), RecAgencyTempRules.maskOf(req.extraHolidays()));
        timesheets.save(t);
        return toResponse(t, a);
    }

    @Transactional
    public TimesheetResponse submit(TenantId tenantId, UUID assignmentId, LocalDate weekStart) {
        RecAgencyTempAssignment a = find(tenantId, assignmentId);
        RecAgencyTimesheet t = week(tenantId, assignmentId, weekStart);
        t.submit();
        timesheets.save(t);
        return toResponse(t, a);
    }

    @Transactional
    public TimesheetResponse approve(TenantId tenantId, UUID assignmentId, LocalDate weekStart, String userName) {
        RecAgencyTempAssignment a = find(tenantId, assignmentId);
        RecAgencyTimesheet t = week(tenantId, assignmentId, weekStart);
        t.approve(userName, amountsOf(t, a));
        timesheets.save(t);
        return toResponse(t, a);
    }

    @Transactional
    public TimesheetResponse reject(TenantId tenantId, UUID assignmentId, LocalDate weekStart, String reason, String userName) {
        RecAgencyTempAssignment a = find(tenantId, assignmentId);
        RecAgencyTimesheet t = week(tenantId, assignmentId, weekStart);
        t.reject(userName, reason);
        timesheets.save(t);
        return toResponse(t, a);
    }

    /** Weeks waiting for approval, oldest first. */
    @Transactional(readOnly = true)
    public List<PendingTimesheet> pending(TenantId tenantId) {
        Map<UUID, RecAgencyTempAssignment> byId = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(tenantId.getValue(), "")) byId.put(a.getId(), a);
        Names names = namesFor(tenantId.getValue());
        List<PendingTimesheet> out = new ArrayList<>();
        for (RecAgencyTimesheet t : timesheets.findByStatus(tenantId.getValue(), RecAgencyTempRules.SUBMITTED)) {
            RecAgencyTempAssignment a = byId.get(t.getAssignmentId());
            if (a == null) continue;
            out.add(new PendingTimesheet(toResponse(t, a), names.candidate(a.getCandidateId()), names.client(a.getClientId()), a.getRoleTitle()));
        }
        return out;
    }

    /** Approved hours per client: what can be billed, what is owed to the temps, and the difference. */
    @Transactional(readOnly = true)
    public List<ClientBillable> billable(TenantId tenantId) {
        Map<UUID, RecAgencyTempAssignment> byId = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(tenantId.getValue(), "")) byId.put(a.getId(), a);
        Names names = namesFor(tenantId.getValue());
        Map<UUID, BigDecimal[]> sums = new LinkedHashMap<>(); // hours, bill, pay, weeks
        for (RecAgencyTimesheet t : timesheets.findByStatus(tenantId.getValue(), RecAgencyTempRules.APPROVED)) {
            RecAgencyTempAssignment a = byId.get(t.getAssignmentId());
            if (a == null || t.getInvoiceId() != null) continue;
            BigDecimal[] s = sums.computeIfAbsent(a.getClientId(), k -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
            s[0] = s[0].add(RecAgencyTempRules.total(t.hours()));
            s[1] = s[1].add(t.getBillAmount());
            s[2] = s[2].add(t.getPayAmount());
            s[3] = s[3].add(BigDecimal.ONE);
        }
        return sums.entrySet().stream()
                .map(e -> new ClientBillable(e.getKey(), names.client(e.getKey()), e.getValue()[3].intValue(), e.getValue()[0], e.getValue()[1],
                        e.getValue()[2], e.getValue()[1].subtract(e.getValue()[2])))
                .sorted(Comparator.comparing(ClientBillable::clientName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Invoices every approved, not-yet-invoiced week for the client in one invoice. The weeks are locked first, so two people invoicing
     * the same client at once cannot bill a week twice, and each week is stamped with the invoice that billed it. Credit notes against
     * the invoice do not release the weeks; if hours must be billed again, that is done by hand.
     */
    @Transactional
    public AgencyInvoiceResponse invoiceClient(TenantId tenantId, UUID clientId, InvoiceTempRequest req) {
        UUID tenant = tenantId.getValue();
        if (req == null || req.invoiceDate() == null) throw new IllegalArgumentException("Choose the invoice date");
        clients.findActiveById(tenant, clientId).orElseThrow(() -> new ResourceNotFoundException("AgencyClient", clientId.toString()));
        Map<UUID, RecAgencyTempAssignment> forClient = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(tenant, "")) if (clientId.equals(a.getClientId())) forClient.put(a.getId(), a);
        if (forClient.isEmpty()) throw new IllegalArgumentException("This client has no temp assignments");

        LocalDate through = req.throughWeekStart() != null ? req.throughWeekStart() : LocalDate.of(9999, 12, 31);
        List<RecAgencyTimesheet> weeks = timesheets.findUninvoicedForUpdate(tenant, forClient.keySet(), through);
        if (weeks.isEmpty()) throw new IllegalArgumentException("There are no approved hours waiting to be invoiced for this client");

        Names names = namesFor(tenant);
        BigDecimal subtotal = BigDecimal.ZERO;
        Map<String, BigDecimal> hoursByTemp = new LinkedHashMap<>();
        for (RecAgencyTimesheet t : weeks) {
            subtotal = subtotal.add(t.getBillAmount());
            hoursByTemp.merge(names.candidate(forClient.get(t.getAssignmentId()).getCandidateId()), RecAgencyTempRules.total(t.hours()), BigDecimal::add);
        }
        String description = RecAgencyTempRules.invoiceDescription(weeks.get(0).getWeekStart(), weeks.get(weeks.size() - 1).getWeekStart(), hoursByTemp);

        AgencyInvoiceResponse invoice = agencyService.issueTempInvoice(tenantId, clientId, description, subtotal, req.invoiceDate(), req.dueDate(), req.includeVat(), req.lowerVat());
        for (RecAgencyTimesheet t : weeks) {
            t.markInvoiced(invoice.id());
            timesheets.save(t);
        }
        return invoice;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private RecAgencyTempAssignment find(TenantId tenantId, UUID id) {
        return assignments.findByTenantAndId(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("TempAssignment", id.toString()));
    }

    private RecAgencyTimesheet week(TenantId tenantId, UUID assignmentId, LocalDate weekStart) {
        checkMonday(weekStart);
        return timesheets.findByWeek(tenantId.getValue(), assignmentId, weekStart)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet", weekStart.toString()));
    }

    private static void checkMonday(LocalDate weekStart) {
        if (weekStart == null || !weekStart.equals(RecAgencyTempRules.weekStart(weekStart))) throw new IllegalArgumentException("A week starts on a Monday");
    }

    /** A candidate can only be on one live assignment at a time. */
    private void checkNoOverlap(UUID tenant, RecAgencyTempAssignment a, UUID ignoreId) {
        for (RecAgencyTempAssignment o : assignments.findActiveForCandidate(tenant, a.getCandidateId())) {
            if (o.getId().equals(ignoreId) || o.getId().equals(a.getId())) continue;
            boolean startsBeforeOtherEnds = o.getEndDate() == null || !a.getStartDate().isAfter(o.getEndDate());
            boolean endsAfterOtherStarts = a.getEndDate() == null || !a.getEndDate().isBefore(o.getStartDate());
            if (startsBeforeOtherEnds && endsAfterOtherStarts) {
                throw new IllegalArgumentException("This candidate is already on another temp assignment over those dates. End that one first");
            }
        }
    }

    private static RecAgencyTempRules.Terms termsOf(AssignmentRequest req) {
        return new RecAgencyTempRules.Terms(req.payRate(), req.billRate(), or(req.overtimeAfterHours(), RecAgencyTempRules.DEFAULT_OVERTIME_AFTER),
                or(req.overtimePayMultiplier(), RecAgencyTempRules.DEFAULT_MULTIPLIER), or(req.overtimeBillMultiplier(), RecAgencyTempRules.DEFAULT_MULTIPLIER),
                or(req.sundayPayMultiplier(), BigDecimal.ONE), or(req.sundayBillMultiplier(), BigDecimal.ONE),
                or(req.holidayPayMultiplier(), BigDecimal.ONE), or(req.holidayBillMultiplier(), BigDecimal.ONE));
    }

    private static BigDecimal or(BigDecimal v, BigDecimal fallback) {
        return v != null ? v : fallback;
    }

    private static RecAgencyTempRules.Amounts amountsOf(RecAgencyTimesheet t, RecAgencyTempAssignment a) {
        return RecAgencyTempRules.amountsFor(t.getWeekStart(), t.hours(), t.getHolidayMask(), a.terms());
    }

    private TimesheetResponse toResponse(RecAgencyTimesheet t, RecAgencyTempAssignment a) {
        boolean fin = RecAgencyTempRules.APPROVED.equals(t.getStatus());
        var am = fin ? new RecAgencyTempRules.Amounts(t.getRegularHours(), t.getOvertimeHours(), t.getPayAmount(), t.getBillAmount(),
                t.getSundayHours() != null ? t.getSundayHours() : BigDecimal.ZERO, t.getHolidayHours() != null ? t.getHolidayHours() : BigDecimal.ZERO) : amountsOf(t, a);
        List<String> kinds = new ArrayList<>();
        List<Boolean> extra = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            boolean marked = RecAgencyTempRules.markedAt(t.getHolidayMask(), i);
            extra.add(marked);
            kinds.add(RecAgencyTempRules.kind(t.getWeekStart().plusDays(i), marked).name());
        }
        return new TimesheetResponse(t.getId(), t.getAssignmentId(), t.getWeekStart(), t.hours(), RecAgencyTempRules.total(t.hours()),
                am.regularHours(), am.overtimeHours(), am.payAmount(), am.billAmount(), am.sundayHours(), am.holidayHours(), kinds, extra, fin, t.getStatus(), t.getNotes(), t.getSubmittedAt(),
                t.getDecidedByName(), t.getDecidedAt(), t.getRejectReason(), t.getInvoiceId(),
                t.getClientResponse(), t.getClientResponseName(), t.getClientResponseAt(), t.getClientComment());
    }

    private AssignmentResponse toResponse(RecAgencyTempAssignment a, Names names) {
        return new AssignmentResponse(a.getId(), a.getClientId(), names.client(a.getClientId()), a.getCandidateId(), names.candidate(a.getCandidateId()),
                a.getRoleTitle(), a.getStartDate(), a.getEndDate(), a.getPayRate(), a.getBillRate(), a.getOvertimeAfterHours(),
                a.getOvertimePayMult(), a.getOvertimeBillMult(), a.getSundayPayMult(), a.getSundayBillMult(),
                a.getHolidayPayMult(), a.getHolidayBillMult(), a.getStatus(), a.getNotes(), a.getCreatedAt());
    }

    private Names namesFor(UUID tenant) {
        Map<UUID, String> c = new HashMap<>();
        for (RecAgencyClient x : clients.findAllForTenant(tenant)) c.put(x.getId(), x.getTradingName());
        Map<UUID, String> p = new HashMap<>();
        for (RecAgencyCandidate x : candidates.findAllForTenant(tenant)) p.put(x.getId(), x.getFullName());
        return new Names(c, p);
    }

    private record Names(Map<UUID, String> clients, Map<UUID, String> candidates) {
        String client(UUID id) { return clients.getOrDefault(id, "Removed client"); }
        String candidate(UUID id) { return candidates.getOrDefault(id, "Removed candidate"); }
    }
}
