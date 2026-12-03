package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.TempReportDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** What leaves the temp staffing screen as a file: the timesheet schedule behind an invoice (PDF) and the payroll export (CSV). */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyTempReportService {

    static final int MAX_EXPORT_DAYS = 366;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final RecAgencyTempAssignmentRepository assignments;
    private final RecAgencyTimesheetRepository timesheets;
    private final RecAgencyClientRepository clients;
    private final RecAgencyCandidateRepository candidates;
    private final RecAgencyInvoiceRepository invoices;
    private final RecAgencyProfileRepository profiles;
    private final DocumentRenderer renderer;

    // ── Temp invoices ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TempInvoiceRow> tempInvoices(TenantId tenantId) {
        Map<UUID, Integer> weeksPerInvoice = new HashMap<>();
        for (RecAgencyTimesheet t : timesheets.findInvoiced(tenantId.getValue())) weeksPerInvoice.merge(t.getInvoiceId(), 1, Integer::sum);
        if (weeksPerInvoice.isEmpty()) return List.of();
        Map<UUID, String> clientNames = new HashMap<>();
        for (RecAgencyClient c : clients.findAllForTenant(tenantId.getValue())) clientNames.put(c.getId(), c.getTradingName());
        List<TempInvoiceRow> out = new ArrayList<>();
        for (RecAgencyInvoice i : invoices.findAllForTenant(tenantId.getValue())) {
            Integer weeks = weeksPerInvoice.get(i.getId());
            if (weeks == null) continue;
            out.add(new TempInvoiceRow(i.getId(), i.getInvoiceNumber(), i.getClientId(), clientNames.getOrDefault(i.getClientId(), "Removed client"),
                    i.getInvoiceDate(), i.getTotal(), i.getStatus(), weeks));
        }
        return out; // findAllForTenant is newest first
    }

    // ── Schedule PDF ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] schedulePdf(TenantId tenantId, UUID invoiceId) {
        return renderer.pdf("temp-schedule", Map.of("m", scheduleModel(tenantId, invoiceId)));
    }

    ScheduleModel scheduleModel(TenantId tenantId, UUID invoiceId) {
        UUID tenant = tenantId.getValue();
        RecAgencyInvoice invoice = invoices.findByTenantAndId(tenant, invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        if (!invoice.isTemp()) throw new IllegalArgumentException("This is a placement fee invoice, which has no timesheet schedule");
        List<RecAgencyTimesheet> weeks = timesheets.findForInvoice(tenant, invoiceId);
        if (weeks.isEmpty()) throw new IllegalArgumentException("No timesheets are recorded against this invoice");

        Map<UUID, RecAgencyTempAssignment> byId = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(tenant, "")) byId.put(a.getId(), a);
        Map<UUID, String> people = new HashMap<>();
        for (RecAgencyCandidate c : candidates.findAllForTenant(tenant)) people.put(c.getId(), c.getFullName());
        String clientName = clients.findActiveById(tenant, invoice.getClientId()).map(RecAgencyClient::getTradingName).orElse("Client");
        String agency = profiles.findByTenantId(tenant).map(RecAgencyProfile::getAgencyName).orElse("Recruitment agency");

        // one section per assignment, in the order of first appearance
        Map<UUID, List<RecAgencyTimesheet>> perAssignment = new LinkedHashMap<>();
        for (RecAgencyTimesheet t : weeks) perAssignment.computeIfAbsent(t.getAssignmentId(), k -> new ArrayList<>()).add(t);

        List<ScheduleSection> sections = new ArrayList<>();
        BigDecimal grandHours = BigDecimal.ZERO, grandAmount = BigDecimal.ZERO;
        for (var e : perAssignment.entrySet()) {
            RecAgencyTempAssignment a = byId.get(e.getKey());
            List<ScheduleRow> rows = new ArrayList<>();
            BigDecimal hours = BigDecimal.ZERO, amount = BigDecimal.ZERO;
            for (RecAgencyTimesheet t : e.getValue()) {
                BigDecimal total = RecAgencyTempRules.total(t.hours());
                rows.add(new ScheduleRow(t.getWeekStart().format(SHORT), t.hours().stream().map(RecruitmentAgencyTempReportService::hrs).toList(), hrs(total),
                        hrs(t.getOvertimeHours()), hrs(t.getSundayHours()), hrs(t.getHolidayHours()), money(t.getBillAmount())));
                hours = hours.add(total);
                amount = amount.add(t.getBillAmount());
            }
            sections.add(new ScheduleSection(a == null ? "Removed assignment" : people.getOrDefault(a.getCandidateId(), "Removed candidate"),
                    a == null ? "" : a.getRoleTitle(), rows, hrs(hours), money(amount)));
            grandHours = grandHours.add(hours);
            grandAmount = grandAmount.add(amount);
        }
        String vat = invoice.getVatAmount().signum() > 0 ? "VAT " + money(invoice.getVatAmount()) + " · Invoice total " + money(invoice.getTotal()) : null;
        return new ScheduleModel(agency, clientName, invoice.getInvoiceNumber(), invoice.getInvoiceDate().format(DAY), invoice.getDescription(),
                sections, hrs(grandHours), money(grandAmount), vat);
    }

    // ── Payroll export ───────────────────────────────────────────────────────

    /**
     * One row per temp per approved week that starts between the two dates, with the hours by kind and the gross pay as approved. It is a
     * report, not a payment: running it twice for the same dates gives the same rows, so pay each week once.
     */
    @Transactional(readOnly = true)
    public String payrollCsv(TenantId tenantId, LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new IllegalArgumentException("Choose the first and last date");
        if (to.isBefore(from)) throw new IllegalArgumentException("The last date is before the first date");
        if (from.plusDays(MAX_EXPORT_DAYS).isBefore(to)) throw new IllegalArgumentException("Choose a period of a year or less");
        UUID tenant = tenantId.getValue();
        Map<UUID, RecAgencyTempAssignment> byId = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(tenant, "")) byId.put(a.getId(), a);
        Map<UUID, String> people = new HashMap<>();
        for (RecAgencyCandidate c : candidates.findAllForTenant(tenant)) people.put(c.getId(), c.getFullName());
        Map<UUID, String> clientNames = new HashMap<>();
        for (RecAgencyClient c : clients.findAllForTenant(tenant)) clientNames.put(c.getId(), c.getTradingName());

        List<String[]> rows = new ArrayList<>();
        for (RecAgencyTimesheet t : timesheets.findApprovedBetween(tenant, from, to)) {
            RecAgencyTempAssignment a = byId.get(t.getAssignmentId());
            if (a == null) continue;
            rows.add(new String[] {
                    people.getOrDefault(a.getCandidateId(), "Removed candidate"), clientNames.getOrDefault(a.getClientId(), "Removed client"), a.getRoleTitle(),
                    t.getWeekStart().toString(), t.getWeekStart().plusDays(6).toString(),
                    RecAgencyCsv.number(t.getRegularHours(), 2), RecAgencyCsv.number(t.getOvertimeHours(), 2),
                    RecAgencyCsv.number(t.getSundayHours() == null ? BigDecimal.ZERO : t.getSundayHours(), 2),
                    RecAgencyCsv.number(t.getHolidayHours() == null ? BigDecimal.ZERO : t.getHolidayHours(), 2),
                    RecAgencyCsv.number(RecAgencyTempRules.total(t.hours()), 2), RecAgencyCsv.number(t.getPayAmount(), 2),
                    t.getDecidedAt() == null ? "" : t.getDecidedAt().atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate().toString() });
        }
        rows.sort(Comparator.<String[], String>comparing(r -> r[0], String.CASE_INSENSITIVE_ORDER).thenComparing(r -> r[3]));

        StringBuilder sb = new StringBuilder("﻿"); // so Excel reads names with accents correctly
        sb.append(RecAgencyCsv.row(List.of("Temp", "Client", "Role", "Week from", "Week to", "Regular hours", "Overtime hours", "Sunday hours",
                "Public holiday hours", "Total hours", "Gross pay (before deductions)", "Approved on"))).append("\r\n");
        for (String[] r : rows) {
            // numbers (cols 5 to 10) are written as they are; text is made safe
            List<String> cells = new ArrayList<>();
            for (int i = 0; i < r.length; i++) cells.add(i >= 5 && i <= 10 ? r[i] : RecAgencyCsv.cell(r[i]));
            sb.append(String.join(",", cells)).append("\r\n");
        }
        return sb.toString();
    }

    // ── Formatting ───────────────────────────────────────────────────────────

    private static String hrs(BigDecimal n) {
        if (n == null || n.signum() == 0) return "–";
        return n.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal n) {
        return "R " + String.format(Locale.ENGLISH, "%,.2f", n == null ? BigDecimal.ZERO : n).replace(',', ' ');
    }
}
