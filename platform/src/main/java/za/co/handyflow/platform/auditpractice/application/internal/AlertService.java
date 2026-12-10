package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Daily sweep that emails firm owners, administrators and managing partners about files whose assembly is due or overdue and whose retention is ending.
 * Off unless auditpractice.alerts.enabled=true. It reads every firm's engagements (that is the point of a sweep), groups them by firm, and only ever
 * emails that firm's own people about that firm's own engagements. Nothing is changed or deleted.
 */
@Slf4j
@Component("auditPracticeAlertService")
@RequiredArgsConstructor
public class AlertService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private record Candidate(UUID tenantId, UUID engagementId, String reference, String name, LocalDate reportIssued, LocalDate assembledOn, LocalDate retentionUntil) {}

    private final JdbcTemplate jdbc;
    private final EmailService email;
    private final SchedulerLease lease;

    @Value("${auditpractice.alerts.enabled:false}")
    private boolean enabled;

    @Scheduled(cron = "0 30 7 * * *", zone = "Africa/Johannesburg")
    public void daily() {
        if (!enabled) return;
        lease.runExclusively("auditpractice-alerts", Duration.ofMinutes(15), () -> sweep(LocalDate.now(SAST)));
    }

    /** Returns the number of digest emails sent. Public so it can be run on demand and tested. */
    public int sweep(LocalDate today) {
        List<Candidate> all = jdbc.query("SELECT e.tenant_id, e.id, e.reference, e.name, "
                        + "(SELECT MAX(p.issued_on) FROM ap_reports p WHERE p.tenant_id = e.tenant_id AND p.engagement_id = e.id AND p.status = 'ISSUED'), "
                        + "f.assembled_on, f.retention_until FROM ap_engagements e "
                        + "LEFT JOIN ap_file_assembly f ON f.tenant_id = e.tenant_id AND f.engagement_id = e.id WHERE e.status <> 'DECLINED'",
                (rs, i) -> new Candidate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class)));
        Map<UUID, List<Candidate>> byFirm = new LinkedHashMap<>();
        for (Candidate c : all) byFirm.computeIfAbsent(c.tenantId(), k -> new ArrayList<>()).add(c);
        int sent = 0;
        for (Map.Entry<UUID, List<Candidate>> firm : byFirm.entrySet()) {
            try {
                if (sweepFirm(firm.getKey(), firm.getValue(), today)) sent++;
            } catch (RuntimeException e) {
                log.warn("Audit practice alert sweep failed for one firm: {}", e.getMessage());
            }
        }
        return sent;
    }

    private boolean sweepFirm(UUID tenantId, List<Candidate> candidates, LocalDate today) {
        List<AlertRules.Alert> fresh = new ArrayList<>();
        List<Object[]> toLog = new ArrayList<>();
        for (Candidate c : candidates) {
            for (AlertRules.Alert a : AlertRules.evaluate(c.reference(), c.name(), c.reportIssued(), c.assembledOn(), c.retentionUntil(), today)) {
                LocalDate last = jdbc.queryForObject("SELECT MAX(sent_on) FROM ap_alert_log WHERE tenant_id = ? AND engagement_id = ? AND kind = ?", LocalDate.class, tenantId, c.engagementId(), a.kind());
                if (AlertRules.due(last, today)) { fresh.add(a); toLog.add(new Object[]{c.engagementId(), a.kind()}); }
            }
        }
        if (fresh.isEmpty()) return false;
        List<String> to = jdbc.query("SELECT DISTINCT u.email FROM ap_members m JOIN users u ON u.id = m.user_id AND u.tenant_id = m.tenant_id AND u.status = 'ACTIVE' "
                        + "WHERE m.tenant_id = ? AND m.active AND m.role IN ('FIRM_OWNER','FIRM_ADMINISTRATOR','MANAGING_PARTNER') AND u.email IS NOT NULL",
                (rs, i) -> rs.getString(1), tenantId);
        if (to.isEmpty()) return false;
        String html = AlertRules.digestHtml(fresh);
        for (String address : to) email.send(address, "Engagement files that need attention", html);
        for (Object[] l : toLog)
            jdbc.update("INSERT INTO ap_alert_log (tenant_id, engagement_id, kind, sent_on, recipients) VALUES (?, ?, ?, ?, ?)", tenantId, l[0], l[1], today, to.size());
        return true;
    }
}
