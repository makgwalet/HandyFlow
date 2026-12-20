package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** POS-5: the optional nightly "today's takings" email to the owner (21:30 SAST, one server only), and its settings. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PosDailySummaryService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    public record Settings(boolean on, String email) {}

    private final JdbcTemplate jdbc;
    private final PosSettingsService settings;
    private final PosSettingsAuditLog auditLog;
    private final TenantFacade tenants;
    private final za.co.handyflow.platform.shared.EmailService email;
    private final SchedulerLease lease;

    @Transactional(readOnly = true)
    public Settings get(TenantId t) {
        return jdbc.query("SELECT daily_summary_on, daily_summary_email FROM pos_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Settings(rs.getBoolean(1), rs.getString(2)) : new Settings(false, null), t.getValue());
    }

    @Transactional
    public Settings update(TenantId t, Settings req) {
        String addr = req.email() == null || req.email().isBlank() ? null : req.email().trim();
        if (req.on()) {
            String p = PosMailRules.addressProblem(addr);
            if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "POS_EMAIL_INVALID");
        } else if (addr != null) {
            String p = PosMailRules.addressProblem(addr);
            if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "POS_EMAIL_INVALID");
        }
        settings.ensureRow(t);
        Settings before = get(t);
        jdbc.update("UPDATE pos_settings SET daily_summary_on = ?, daily_summary_email = ?, updated_at = NOW() WHERE tenant_id = ?", req.on(), addr, t.getValue());
        List<PosSetupRules.Change> changes = new ArrayList<>();
        if (before.on() != req.on()) changes.add(new PosSetupRules.Change("dailySummaryOn", String.valueOf(before.on()), String.valueOf(req.on())));
        if (!java.util.Objects.equals(before.email(), addr)) changes.add(new PosSetupRules.Change("dailySummaryEmail", before.email(), addr));
        auditLog.record(t, changes, "SETTINGS");
        return new Settings(req.on(), addr);
    }

    // ── the nightly run ──────────────────────────────────────────────────────

    @Scheduled(cron = "0 30 21 * * *", zone = "Africa/Johannesburg")
    public void nightly() {
        lease.runExclusively("pos-daily-summary", Duration.ofMinutes(20), () -> sendAll(LocalDate.now(SAST)));
    }

    /** Public so an admin job or a test can run it for a given day. Each business on its own: one failure never stops the rest. */
    public int sendAll(LocalDate day) {
        record Target(UUID tenant, String to) {}
        List<Target> targets = jdbc.query("SELECT tenant_id, daily_summary_email FROM pos_settings WHERE daily_summary_on AND daily_summary_email IS NOT NULL "
                        + "AND (daily_summary_last_sent IS NULL OR daily_summary_last_sent < ?)",
                (rs, i) -> new Target(rs.getObject(1, UUID.class), rs.getString(2)), java.sql.Date.valueOf(day));
        int sent = 0;
        for (Target x : targets) {
            try {
                TenantId t = TenantId.of(x.tenant());
                PosDailySummary.Day d = build(t, day);
                if (PosDailySummary.worthSending(d) && PosMailRules.addressProblem(x.to()) == null) {
                    email.send(x.to().trim(), PosDailySummary.subject(d), PosDailySummary.html(d));
                    sent++;
                }
                jdbc.update("UPDATE pos_settings SET daily_summary_last_sent = ? WHERE tenant_id = ?", java.sql.Date.valueOf(day), x.tenant());
            } catch (Exception e) {
                log.warn("[POS] Daily summary failed for tenant {}: {}", x.tenant(), e.toString());
            }
        }
        log.info("[POS] Daily summary for {}: {} sent of {} on", day, sent, targets.size());
        return sent;
    }

    @Transactional(readOnly = true)
    public PosDailySummary.Day build(TenantId t, LocalDate day) {
        Timestamp from = Timestamp.valueOf(day.atStartOfDay()), to = Timestamp.valueOf(day.plusDays(1).atStartOfDay());
        UUID id = t.getValue();
        List<PosDailySummary.Tender> tenders = new ArrayList<>();
        BigDecimal[] sum = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        int[] n = {0};
        jdbc.query("SELECT payment_method, COUNT(*), COALESCE(SUM(total_amount),0), COALESCE(SUM(vat_amount),0), COALESCE(SUM(discount_amount),0) "
                + "FROM pos_transactions WHERE tenant_id = ? AND original_transaction_id IS NULL AND status IN ('COMPLETED','REFUNDED') "
                + "AND created_at >= ? AND created_at < ? GROUP BY payment_method ORDER BY 3 DESC", rs -> {
            tenders.add(new PosDailySummary.Tender(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3)));
            n[0] += rs.getInt(2); sum[0] = sum[0].add(rs.getBigDecimal(3)); sum[1] = sum[1].add(rs.getBigDecimal(4)); sum[2] = sum[2].add(rs.getBigDecimal(5));
        }, id, from, to);
        int[] refunds = {0}; BigDecimal[] refundSum = {BigDecimal.ZERO};
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(total_amount),0) FROM pos_transactions WHERE tenant_id = ? AND original_transaction_id IS NOT NULL AND status = 'COMPLETED' "
                + "AND created_at >= ? AND created_at < ?", rs -> { refunds[0] = rs.getInt(1); refundSum[0] = rs.getBigDecimal(2); }, id, from, to);
        int[] voids = {0}; BigDecimal[] voidSum = {BigDecimal.ZERO};
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(total_amount),0) FROM pos_transactions WHERE tenant_id = ? AND status = 'VOIDED' AND voided_at >= ? AND voided_at < ?",
                rs -> { voids[0] = rs.getInt(1); voidSum[0] = rs.getBigDecimal(2); }, id, from, to);
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM pos_cash_sessions WHERE tenant_id = ? AND status = 'OPEN'", Integer.class, id);
        int[] diffs = {0}; BigDecimal[] diffSum = {BigDecimal.ZERO};
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(cash_variance),0) FROM pos_cash_sessions WHERE tenant_id = ? AND status = 'CLOSED' AND cash_variance IS NOT NULL "
                + "AND cash_variance <> 0 AND closed_at >= ? AND closed_at < ?", rs -> { diffs[0] = rs.getInt(1); diffSum[0] = rs.getBigDecimal(2); }, id, from, to);
        String company = tenants.findTenantDetails(t).map(d -> d.companyName()).orElse("Your business");
        return new PosDailySummary.Day(day, company, n[0], sum[0], sum[1], sum[2], tenders, refunds[0], refundSum[0], voids[0], voidSum[0],
                open == null ? 0 : open, diffs[0], diffSum[0]);
    }
}
