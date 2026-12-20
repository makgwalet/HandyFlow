package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.property.application.document.PropertyDocFormat;
import za.co.handyflow.platform.property.application.internal.LedgerService.LeaseRow;
import za.co.handyflow.platform.property.application.internal.PropertyEmailText.DigestSection;
import za.co.handyflow.platform.property.application.internal.PropertyMailer.Outcome;
import za.co.handyflow.platform.property.domain.model.CpaNoticeCalculator;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.domain.model.ReminderPlan;
import za.co.handyflow.platform.property.dto.CommsDtos.*;
import za.co.handyflow.platform.property.dto.LedgerDtos.ArrearsRow;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What the module says to tenants and to staff: notices and statements on request, arrears reminders, CPA alerts, the weekly digest. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyCommsService {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final NoticeService notices;
    private final PropertyDocumentService documents;
    private final PropertyMailer mailer;
    private final TenantFacade tenantFacade;

    // ── Settings and log ────────────────────────────────────────────────────

    public CommsSettings settings(TenantId tenantId) {
        ledger.settings(tenantId);   // makes sure the row exists
        return jdbc.queryForObject("SELECT reminders_enabled, reminder_steps, digest_enabled, notify_email, reply_to_email FROM property_settings WHERE tenant_id = ?",
                (rs, i) -> new CommsSettings(rs.getBoolean(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getString(5)), tenantId.getValue());
    }

    public CommsSettings save(TenantId tenantId, CommsSettingsRequest r) {
        ledger.settings(tenantId);
        String steps = ReminderPlan.parse(r.reminderSteps()).stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
        jdbc.update("UPDATE property_settings SET reminders_enabled = ?, reminder_steps = ?, digest_enabled = ?, notify_email = ?, reply_to_email = ?, updated_at = now() WHERE tenant_id = ?",
                r.remindersEnabled(), steps, r.digestEnabled(), blank(r.notifyEmail()), blank(r.replyToEmail()), tenantId.getValue());
        return settings(tenantId);
    }

    public List<MessageRow> messages(TenantId tenantId, UUID leaseId) {
        ledger.lease(tenantId, leaseId);
        return jdbc.query("SELECT id, kind, subject, to_email, status, error, created_at FROM lease_messages WHERE lease_id = ? AND tenant_id = ? ORDER BY created_at DESC LIMIT 100",
                (rs, i) -> new MessageRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getTimestamp(7).toLocalDateTime()), leaseId, tenantId.getValue());
    }

    // ── On request ──────────────────────────────────────────────────────────

    /** Emails a recorded notice to the tenant as a PDF and marks it sent. */
    public MessageRow sendNotice(TenantId tenantId, UUID leaseId, UUID noticeId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        needEmail(lease);
        var n = notices.notices(tenantId, leaseId).stream().filter(x -> x.id().equals(noticeId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Notice", noticeId.toString()));
        byte[] pdf = documents.noticePdf(tenantId, leaseId, noticeId);
        String landlord = mailer.fromName(tenantId);
        String what = "CPA_EXPIRY".equals(n.type()) ? "notice about the end of your lease" : "notice";
        Outcome o = mailer.send(tenantId, leaseId, PropertyMailer.NOTICE, noticeId, null, lease.email(), "Notice " + n.number() + " - " + landlord,
                PropertyEmailText.cover(lease.lessee(), landlord, contact(tenantId), what),
                List.of(new EmailService.Attachment(PropertyDocumentService.fileName("Notice", n.number()), pdf, "application/pdf")));
        if (o == Outcome.SENT) jdbc.update("UPDATE lease_notices SET sent_at = now(), sent_to = ? WHERE id = ? AND tenant_id = ?", lease.email(), noticeId, tenantId.getValue());
        if (o == Outcome.FAILED) throw new HandyFlowException("The email could not be sent. Check the address and try again.", HttpStatus.BAD_GATEWAY, "EMAIL_FAILED");
        return last(tenantId, leaseId);
    }

    public MessageRow sendStatement(TenantId tenantId, UUID leaseId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        needEmail(lease);
        byte[] pdf = documents.statementPdf(tenantId, leaseId, null, null);
        String landlord = mailer.fromName(tenantId);
        Outcome o = mailer.send(tenantId, leaseId, PropertyMailer.STATEMENT, null, null, lease.email(), "Your statement - " + landlord,
                PropertyEmailText.cover(lease.lessee(), landlord, contact(tenantId), "statement"),
                List.of(new EmailService.Attachment(PropertyDocumentService.fileName("Statement", lease.unitLabel()), pdf, "application/pdf")));
        if (o == Outcome.FAILED) throw new HandyFlowException("The email could not be sent. Check the address and try again.", HttpStatus.BAD_GATEWAY, "EMAIL_FAILED");
        return last(tenantId, leaseId);
    }

    // ── Arrears reminders (R-ARR-05) ────────────────────────────────────────

    /** One email per tenant per step, listing what is overdue. A step is never sent twice for the same oldest charge. */
    public RunResult runReminders(TenantId tenantId, LocalDate today) {
        CommsSettings cs = settings(tenantId);
        if (!cs.remindersEnabled()) return new RunResult(0, 0, 0);
        List<Integer> steps = ReminderPlan.parse(cs.reminderSteps());
        int grace = ledger.settings(tenantId).graceDays();
        String landlord = mailer.fromName(tenantId);
        String contact = contact(tenantId);
        String bank = bankLine(tenantId);
        int sent = 0, skipped = 0, failed = 0;
        for (ArrearsRow row : ledger.arrears(tenantId, today)) {
            try {
                LeaseRow lease = ledger.lease(tenantId, row.leaseId());
                if (!"ACTIVE".equals(lease.status()) || lease.email() == null || lease.email().isBlank()) { skipped++; continue; }
                var overdue = ledger.openCharges(tenantId, row.leaseId()).stream().filter(o -> RentEngine.overdue(o.due(), grace, today)).toList();
                if (overdue.isEmpty()) { skipped++; continue; }
                var oldest = overdue.get(0);                       // openCharges is ordered by due date
                long days = RentEngine.daysOverdue(oldest.due(), grace, today);
                int step = ReminderPlan.stepDue(days, steps, lastStep(oldest.id()));
                if (step == 0) { skipped++; continue; }
                String tone = ReminderPlan.tone(step, steps.size());
                List<String> lines = new ArrayList<>();
                BigDecimal total = BigDecimal.ZERO;
                for (var o : overdue) {
                    lines.add((o.chargeType() == null ? "Charge" : o.chargeType().charAt(0) + o.chargeType().substring(1).toLowerCase().replace('_', ' '))
                            + " due " + PropertyDocFormat.date(o.due()) + ": " + PropertyDocFormat.money(o.owing()));
                    total = total.add(o.owing());
                }
                String ref = PropertyDocBuilderRef.of(lease.id());
                Outcome out = mailer.send(tenantId, lease.id(), PropertyMailer.REMINDER, oldest.id(), step, lease.email(), PropertyEmailText.reminderSubject(tone, landlord),
                        PropertyEmailText.reminder(tone, lease.lessee(), landlord, contact, PropertyDocFormat.money(total), days, lines, bank, ref), null);
                switch (out) { case SENT -> sent++; case SKIPPED -> skipped++; default -> failed++; }
            } catch (Exception e) {
                failed++;
                log.error("[Property] Reminder failed for lease={}: {}", row.leaseId(), e.getMessage(), e);
            }
        }
        if (sent + failed > 0) log.info("[Property] tenant={} reminders sent={} skipped={} failed={}", tenantId.getValue(), sent, skipped, failed);
        return new RunResult(sent, skipped, failed);
    }

    private int lastStep(UUID chargeId) {
        Integer s = jdbc.queryForObject("SELECT COALESCE(max(step), 0) FROM lease_messages WHERE kind = 'REMINDER' AND ref_id = ? AND status = 'SENT'", Integer.class, chargeId);
        return s == null ? 0 : s;
    }

    // ── CPA alerts to staff (R-CPA-02, PR-D11 a) ────────────────────────────

    /**
     * The tenant is not emailed by the clock. Staff are told when a lease's notice window opens (step 1) and when 10 business days are
     * left (step 2), and press send on the notice themselves.
     */
    public RunResult cpaAlerts(TenantId tenantId, LocalDate today) {
        String staff = mailer.staffAddress(tenantId);
        if (staff == null) return new RunResult(0, 0, 0);
        int sent = 0, skipped = 0, failed = 0;
        List<UUID> ids = jdbc.queryForList("SELECT id FROM leases WHERE tenant_id = ? AND deleted_at IS NULL AND status = 'ACTIVE' AND cpa_applies = TRUE AND end_date IS NOT NULL AND end_date > ?",
                UUID.class, tenantId.getValue(), today);
        for (UUID id : ids) {
            try {
                var st = notices.status(tenantId, id);
                if (st.expiryNotice() != null || st.endDate() == null) { skipped++; continue; }
                int step = 0;
                if (!today.isBefore(st.windowFrom()) && !today.isAfter(st.windowTo())) step = st.businessDaysLeft() <= 10 ? 2 : 1;
                if (step == 0) { skipped++; continue; }
                LeaseRow lease = ledger.lease(tenantId, id);
                UUID ref = UUID.nameUUIDFromBytes((id + "|" + st.endDate()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String subject = (step == 1 ? "Lease expiry notice can be given now - " : "Lease expiry notice: " + st.businessDaysLeft() + " business days left - ") + lease.unitLabel();
                String html = PropertyEmailText.digest(mailer.fromName(tenantId), PropertyDocFormat.date(today), List.of(new DigestSection(subject, List.of(
                        lease.lessee() + " (" + lease.unitLabel() + ") lease ends " + PropertyDocFormat.date(st.endDate()) + ".",
                        "The notice window runs " + PropertyDocFormat.date(st.windowFrom()) + " to " + PropertyDocFormat.date(st.windowTo()) + ".",
                        "Open the lease, record the expiry notice and press send. The tenant is not emailed automatically."))));
                Outcome o = mailer.send(tenantId, id, PropertyMailer.CPA_ALERT, ref, step, staff, subject, html, null);
                switch (o) { case SENT -> sent++; case SKIPPED -> skipped++; default -> failed++; }
            } catch (Exception e) {
                failed++;
                log.error("[Property] CPA alert failed for lease={}: {}", id, e.getMessage(), e);
            }
        }
        return new RunResult(sent, skipped, failed);
    }

    // ── Weekly digest ───────────────────────────────────────────────────────

    public RunResult digest(TenantId tenantId, LocalDate today, boolean force) {
        if (!force && !settings(tenantId).digestEnabled()) return new RunResult(0, 0, 0);
        String staff = mailer.staffAddress(tenantId);
        if (staff == null) return new RunResult(0, 1, 0);
        List<ArrearsRow> arrears = ledger.arrears(tenantId, today);
        List<String> arrearsLines = arrears.stream().limit(10).map(a -> a.lessee() + ", " + a.unit() + ": " + PropertyDocFormat.money(a.overdue()) + " overdue, " + a.oldestDaysOverdue() + " days").toList();
        List<String> ending = jdbc.query("""
                SELECT l.lessee_name, u.unit_number, l.end_date FROM leases l JOIN property_units u ON u.id = l.unit_id
                 WHERE l.tenant_id = ? AND l.deleted_at IS NULL AND l.status = 'ACTIVE' AND l.end_date BETWEEN ? AND ? ORDER BY l.end_date LIMIT 15
                """, (rs, i) -> rs.getString(1) + ", unit " + rs.getString(2) + ": ends " + PropertyDocFormat.date(rs.getDate(3).toLocalDate()),
                tenantId.getValue(), java.sql.Date.valueOf(today), java.sql.Date.valueOf(today.plusDays(120)));
        LocalDate nextMonth = today.plusMonths(1).withDayOfMonth(1);
        List<String> escalations = jdbc.query("""
                SELECT l.lessee_name, u.unit_number, l.escalation_rate FROM leases l JOIN property_units u ON u.id = l.unit_id
                 WHERE l.tenant_id = ? AND l.deleted_at IS NULL AND l.status = 'ACTIVE' AND l.escalation_rate > 0
                   AND EXTRACT(MONTH FROM l.start_date) = ? AND EXTRACT(YEAR FROM l.start_date) < ? ORDER BY u.unit_number LIMIT 15
                """, (rs, i) -> rs.getString(1) + ", unit " + rs.getString(2) + ": rent goes up " + rs.getBigDecimal(3).stripTrailingZeros().toPlainString() + "% on "
                        + PropertyDocFormat.date(nextMonth) + ". Tell the tenant before then.", tenantId.getValue(), nextMonth.getMonthValue(), nextMonth.getYear());
        List<String> deposits = jdbc.query("""
                SELECT l.lessee_name, u.unit_number, s.refund_due FROM leases l JOIN property_units u ON u.id = l.unit_id
                  LEFT JOIN deposit_settlements s ON s.lease_id = l.id
                 WHERE l.tenant_id = ? AND l.deleted_at IS NULL AND l.deposit_amount > 0 AND l.status IN ('TERMINATED','EXPIRED') AND s.lease_id IS NULL
                   AND l.end_date IS NOT NULL AND l.end_date < ? ORDER BY l.end_date LIMIT 15
                """, (rs, i) -> rs.getString(1) + ", unit " + rs.getString(2) + ": lease ended and the deposit is not settled yet.", tenantId.getValue(), java.sql.Date.valueOf(today));
        String html = PropertyEmailText.digest(mailer.fromName(tenantId), PropertyDocFormat.date(today), List.of(
                new DigestSection("Overdue rent (" + arrears.size() + ")", arrearsLines), new DigestSection("Leases ending in the next 120 days", ending),
                new DigestSection("Rent increases next month", escalations), new DigestSection("Deposits to settle", deposits)));
        Outcome o = mailer.send(tenantId, null, PropertyMailer.DIGEST, null, null, staff, "Your property week - " + PropertyDocFormat.date(today), html, null);
        return o == Outcome.SENT ? new RunResult(1, 0, 0) : o == Outcome.SKIPPED ? new RunResult(0, 1, 0) : new RunResult(0, 0, 1);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private MessageRow last(TenantId tenantId, UUID leaseId) { return messages(tenantId, leaseId).get(0); }

    private static void needEmail(LeaseRow l) {
        if (l.email() == null || l.email().isBlank())
            throw new HandyFlowException("This tenant has no email address. Add one on the lease first.", HttpStatus.BAD_REQUEST, "NO_EMAIL");
    }

    private String contact(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        if (t == null) return null;
        List<String> p = new ArrayList<>();
        if (t.phone() != null && !t.phone().isBlank()) p.add(t.phone());
        if (t.email() != null && !t.email().isBlank()) p.add(t.email());
        return String.join(" · ", p);
    }

    private String bankLine(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        if (t == null || t.bankAccount() == null || t.bankAccount().isBlank()) return null;
        List<String> p = new ArrayList<>();
        if (t.bankName() != null && !t.bankName().isBlank()) p.add(t.bankName());
        p.add("account " + t.bankAccount());
        if (t.bankBranch() != null && !t.bankBranch().isBlank()) p.add("branch " + t.bankBranch());
        return String.join(", ", p);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    /** The same six-character lease reference the statement and slip print. */
    private static final class PropertyDocBuilderRef {
        static String of(UUID id) { return za.co.handyflow.platform.property.application.document.PropertyDocBuilder.shortRef(id); }
    }
}
