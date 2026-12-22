package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.hr.domain.model.PayRunWorkflowRules;
import za.co.handyflow.platform.hr.domain.model.PayslipDeliveryRules;
import za.co.handyflow.platform.hr.domain.model.PayslipDeliveryRules.Candidate;
import za.co.handyflow.platform.hr.domain.model.PayslipDeliveryRules.Decision;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayRunRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayslipRepository;
import za.co.handyflow.platform.hr.dto.LeaveBalanceResponse;
import za.co.handyflow.platform.hr.dto.PayslipDeliveryDtos;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Payslips by e-mail, and a pack of a run's payslips (HR audit 2.8). E-mailing is off until a payroll configurer turns it on. Only finalised runs
 * are sent or packed. Each attempt is logged, and the log holds the address that was tried but never an error message from the mail server.
 * The payslip PDF is sent as it is printed: it is not password-protected, so the people who turn this on should know a mailbox is not a safe.
 * Sending is not one transaction on purpose: a mail that has gone out must stay in the log even if a later one fails.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayslipDeliveryService {

    private final JdbcTemplate jdbc;
    private final HrPayRunRepository payRuns;
    private final HrPayslipRepository payslips;
    private final HrEmployeeRepository employees;
    private final PayslipPdfGenerator pdfs;
    private final LeaveService leave;
    private final HrDocumentContext context;
    private final EmailService email;

    // ---- settings ----

    public PayslipDeliveryDtos.Settings settings(TenantId tenantId) {
        List<PayslipDeliveryDtos.Settings> rows = jdbc.query("SELECT email_enabled, set_at FROM hr_payslip_delivery_settings WHERE tenant_id = ?",
                (rs, i) -> new PayslipDeliveryDtos.Settings(rs.getBoolean(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toLocalDateTime()), tenantId.getValue());
        return rows.isEmpty() ? new PayslipDeliveryDtos.Settings(false, null) : rows.get(0);
    }

    @Transactional
    public PayslipDeliveryDtos.Settings save(TenantId tenantId, PayslipDeliveryDtos.SetSettings req, UUID by) {
        if (by == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        String why = PayslipDeliveryRules.reasonProblem(req.reason());
        if (why != null) throw new IllegalArgumentException(why);
        boolean old = settings(tenantId).emailEnabled();
        jdbc.update("""
                INSERT INTO hr_payslip_delivery_settings (tenant_id, email_enabled, set_by, set_at) VALUES (?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET email_enabled = EXCLUDED.email_enabled, set_by = EXCLUDED.set_by, set_at = NOW()
                """, tenantId.getValue(), req.emailEnabled(), by);
        jdbc.update("INSERT INTO hr_payslip_delivery_settings_history (tenant_id, old_enabled, new_enabled, reason, changed_by) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), old, req.emailEnabled(), req.reason().trim(), by);
        return settings(tenantId);
    }

    // ---- status ----

    private record Last(String status, String detail, java.time.LocalDateTime at, LocalDate lastSent) {}

    private HrPayRun issuedRun(TenantId tenantId, UUID payRunId) {
        HrPayRun run = payRuns.findByTenantAndId(tenantId, payRunId).orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        if (!PayRunWorkflowRules.isIssued(run.getStatus())) throw new IllegalStateException("Payslips can be e-mailed or packed once the pay run has been finalised.");
        return run;
    }

    private Map<UUID, HrEmployee> peopleOf(TenantId tenantId, List<HrPayslip> slips) {
        Set<UUID> ids = new HashSet<>();
        for (HrPayslip s : slips) ids.add(s.getEmployeeId());
        Map<UUID, HrEmployee> byId = new HashMap<>();
        for (HrEmployee e : employees.findAllById(ids)) if (tenantId.getValue().equals(e.getTenantId())) byId.put(e.getId(), e);
        return byId;
    }

    private Map<UUID, Last> lastAttempts(TenantId tenantId, UUID payRunId) {
        Map<UUID, Last> out = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (payslip_id) payslip_id, status, detail, attempted_at,
                       (SELECT MAX(s.attempted_at)::date FROM hr_payslip_email_log s WHERE s.tenant_id = l.tenant_id AND s.payslip_id = l.payslip_id AND s.status = 'SENT') AS last_sent
                FROM hr_payslip_email_log l WHERE tenant_id = ? AND pay_run_id = ? ORDER BY payslip_id, attempted_at DESC
                """, rs -> {
            java.sql.Date d = rs.getDate("last_sent");
            out.put(rs.getObject("payslip_id", UUID.class), new Last(rs.getString("status"), rs.getString("detail"), rs.getTimestamp("attempted_at").toLocalDateTime(), d == null ? null : d.toLocalDate()));
        }, tenantId.getValue(), payRunId);
        return out;
    }

    @Transactional(readOnly = true)
    public PayslipDeliveryDtos.Status status(TenantId tenantId, UUID payRunId) {
        HrPayRun run = issuedRun(tenantId, payRunId);
        List<HrPayslip> slips = payslips.findByPayRun(payRunId);
        Map<UUID, HrEmployee> people = peopleOf(tenantId, slips);
        Map<UUID, Last> last = lastAttempts(tenantId, payRunId);
        List<PayslipDeliveryDtos.Line> lines = new ArrayList<>();
        int sent = 0, failed = 0, notSent = 0;
        for (HrPayslip s : slips) {
            HrEmployee e = people.get(s.getEmployeeId());
            Last l = last.get(s.getId());
            String st = l == null ? "NOT_SENT" : l.status();
            if (st.equals("SENT")) sent++; else if (st.equals("FAILED")) failed++; else notSent++;
            lines.add(new PayslipDeliveryDtos.Line(s.getId(), e == null ? "(not found)" : e.getFullName(), e == null ? "" : PayslipDeliveryRules.masked(e.getEmail()),
                    st, l == null ? null : l.detail(), l == null ? null : l.at()));
        }
        lines.sort(Comparator.comparing(PayslipDeliveryDtos.Line::employeeName, String.CASE_INSENSITIVE_ORDER));
        return new PayslipDeliveryDtos.Status(payRunId, run.getPayRunNumber(), settings(tenantId).emailEnabled(), sent, failed, notSent, lines);
    }

    // ---- sending ----

    public PayslipDeliveryDtos.SendResult send(TenantId tenantId, UUID payRunId, boolean resend, UUID by) {
        if (by == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        if (!settings(tenantId).emailEnabled()) throw new IllegalStateException("E-mailing payslips is switched off. Turn it on under Payroll checks first.");
        HrPayRun run = issuedRun(tenantId, payRunId);
        List<HrPayslip> slips = payslips.findByPayRun(payRunId);
        Map<UUID, HrEmployee> people = peopleOf(tenantId, slips);
        Map<UUID, Last> last = lastAttempts(tenantId, payRunId);
        List<Candidate> candidates = new ArrayList<>();
        for (HrPayslip s : slips) {
            HrEmployee e = people.get(s.getEmployeeId());
            Last l = last.get(s.getId());
            candidates.add(new Candidate(s.getId(), s.getEmployeeId(), e == null ? null : e.getEmail(), l == null ? null : l.lastSent()));
        }
        List<Decision> plan = PayslipDeliveryRules.plan(candidates, resend);
        Map<UUID, HrPayslip> slipById = new HashMap<>();
        for (HrPayslip s : slips) slipById.put(s.getId(), s);
        String employer = context.of(tenantId).employer().name();
        LocalDate today = BusinessTime.sastToday();
        int sent = 0, failed = 0, skipped = 0, remaining = 0;
        List<String> notes = new ArrayList<>();
        int tried = 0;
        for (Decision d : plan) {
            if (!d.send()) { skipped++; continue; }
            if (tried >= PayslipDeliveryRules.BATCH) { remaining++; continue; }
            tried++;
            HrEmployee e = people.get(d.employeeId());
            HrPayslip s = slipById.get(d.payslipId());
            try {
                List<LeaveBalanceResponse> balances = List.of();
                if ("ACTIVE".equals(e.getStatus())) {
                    try { balances = leave.balances(tenantId, e.getId(), today.getYear()); } catch (RuntimeException ex) { balances = List.of(); }
                }
                byte[] pdf = pdfs.generate(tenantId, s, e, run, balances, today);
                email.sendNow(d.to(), PayslipDeliveryRules.subject(employer, run.getPayRunNumber()),
                        PayslipDeliveryRules.html(employer, e.getFirstName(), run.getPayRunNumber(), run.getPeriodEnd()),
                        PayslipDeliveryRules.attachmentName(e.getEmployeeNumber(), run.getPayRunNumber()), pdf);
                record(tenantId, run.getId(), s.getId(), e.getId(), d.to(), "SENT", null, by);
                sent++;
            } catch (Exception ex) {
                record(tenantId, run.getId(), s.getId(), e.getId(), d.to(), "FAILED", PayslipDeliveryRules.failureDetail(ex), by);
                failed++;
            }
        }
        if (skipped > 0) notes.add(skipped + " payslips were skipped (no valid address, or already sent).");
        if (remaining > 0) notes.add(remaining + " more are waiting. Press the button again to send the next batch.");
        if (failed > 0) notes.add(failed + " could not be sent. Check the addresses and the mail settings, then try again.");
        log.info("Payslip e-mail run={} sent={} failed={} skipped={} remaining={}", run.getPayRunNumber(), sent, failed, skipped, remaining);
        return new PayslipDeliveryDtos.SendResult(sent, failed, skipped, remaining, notes);
    }

    private void record(TenantId tenantId, UUID runId, UUID payslipId, UUID employeeId, String to, String status, String detail, UUID by) {
        jdbc.update("INSERT INTO hr_payslip_email_log (tenant_id, pay_run_id, payslip_id, employee_id, sent_to, status, detail, attempted_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), runId, payslipId, employeeId, to, status, detail, by);
    }

    // ---- the pack ----

    /** Every payslip of a finalised run as a ZIP of PDFs, one folder named for the run. Holds everyone's pay: for people who may export payroll. */
    @Transactional(readOnly = true)
    public byte[] pack(TenantId tenantId, UUID payRunId) {
        HrPayRun run = issuedRun(tenantId, payRunId);
        List<HrPayslip> slips = payslips.findByPayRun(payRunId);
        if (slips.size() > PayslipDeliveryRules.PACK_LIMIT)
            throw new IllegalStateException("This run has more than " + PayslipDeliveryRules.PACK_LIMIT + " payslips, which is too many for one pack. Download them one by one.");
        Map<UUID, HrEmployee> people = peopleOf(tenantId, slips);
        LocalDate today = BusinessTime.sastToday();
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(); ZipOutputStream zip = new ZipOutputStream(bytes)) {
            Set<String> used = new HashSet<>();
            for (HrPayslip s : slips) {
                HrEmployee e = people.get(s.getEmployeeId());
                if (e == null) continue;
                List<LeaveBalanceResponse> balances = List.of();
                if ("ACTIVE".equals(e.getStatus())) {
                    try { balances = leave.balances(tenantId, e.getId(), today.getYear()); } catch (RuntimeException ex) { balances = List.of(); }
                }
                String name = PayslipDeliveryRules.packEntry(e.getEmployeeNumber(), e.getLastName(), run.getPayRunNumber());
                if (!used.add(name)) name = name.replace(".pdf", " " + s.getId().toString().substring(0, 8) + ".pdf");
                zip.putNextEntry(new ZipEntry(name));
                zip.write(pdfs.generate(tenantId, s, e, run, balances, today));
                zip.closeEntry();
            }
            zip.finish();
            return bytes.toByteArray();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("The pack could not be made.");
        }
    }
}
