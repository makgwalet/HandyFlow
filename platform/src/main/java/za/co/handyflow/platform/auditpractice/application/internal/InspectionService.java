package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A read-only view of what the firm has recorded, engagement by engagement and for quality management, for an inspector or a partner to read. Nothing is scored or concluded. Every query is limited to the firm. */
@Service("auditPracticeInspectionService")
@RequiredArgsConstructor
public class InspectionService {

    public record EngagementRow(UUID id, String reference, String name, String status, int workpapers, int workpapersLocked, int reviewNotesNotCleared,
                                int misstatementsUnresolved, int misstatementsUncorrected, int checklistItemsOpen, boolean qualityReviewSignedOff,
                                String representationStatus, LocalDate reportIssued, LocalDate fileAssembled, LocalDate retainUntil,
                                String assemblyStatus, LocalDate assemblyDue, int changesAfterAssembly) {}
    public record Firm(int activeRisks, int activeRisksWithoutResponse, int activeResponses, int activeResponsesNeverChecked, LocalDate latestCheck,
                       int deficienciesNotClosed, int deficienciesClosed) {}
    public record Overview(Firm firm, List<EngagementRow> engagements) {}

    public record Series(String key, String label, List<Integer> values) {}
    public record Trends(List<String> months, List<Series> series, List<BigDecimal> hours) {}

    private final JdbcTemplate jdbc;

    private static final org.springframework.jdbc.core.ResultSetExtractor<Map<String, Integer>> MONTHLY = rs -> {
        Map<String, Integer> m = new HashMap<>();
        while (rs.next()) m.put(rs.getString(1), rs.getInt(2));
        return m;
    };

    /** Counts per month for the last n months (12 by default). What was recorded in each month, nothing more: no target, no score, no judgement. */
    @Transactional(readOnly = true)
    public Trends trends(TenantId t, Integer monthsAsked) {
        int n = TrendRules.clamp(monthsAsked);
        LocalDate today = LocalDate.now();
        List<String> months = TrendRules.months(today, n);
        java.sql.Date from = java.sql.Date.valueOf(TrendRules.from(today, n));
        UUID tid = t.getValue();
        List<Series> series = List.of(
                new Series("engagements", "Engagements opened", TrendRules.fill(months, jdbc.query("SELECT to_char(e.created_at::date, 'YYYY-MM'), count(*) FROM ap_engagements e WHERE e.tenant_id = ? AND e.created_at::date >= ? GROUP BY 1", MONTHLY, tid, from))),
                new Series("reports", "Reports issued", TrendRules.fill(months, jdbc.query("SELECT to_char(p.issued_on, 'YYYY-MM'), count(*) FROM ap_reports p WHERE p.tenant_id = ? AND p.status = 'ISSUED' AND p.issued_on >= ? GROUP BY 1", MONTHLY, tid, from))),
                new Series("misstatements", "Misstatements recorded", TrendRules.fill(months, jdbc.query("SELECT to_char(m.created_at::date, 'YYYY-MM'), count(*) FROM ap_misstatements m WHERE m.tenant_id = ? AND m.created_at::date >= ? GROUP BY 1", MONTHLY, tid, from))),
                new Series("checks", "Quality checks done", TrendRules.fill(months, jdbc.query("SELECT to_char(c.checked_on, 'YYYY-MM'), count(*) FROM ap_qm_checks c WHERE c.tenant_id = ? AND c.checked_on >= ? GROUP BY 1", MONTHLY, tid, from))),
                new Series("deficiencies", "Deficiencies raised", TrendRules.fill(months, jdbc.query("SELECT to_char(d.raised_at::date, 'YYYY-MM'), count(*) FROM ap_qm_deficiencies d WHERE d.tenant_id = ? AND d.raised_at::date >= ? GROUP BY 1", MONTHLY, tid, from))));
        Map<String, BigDecimal> h = new HashMap<>();
        jdbc.query("SELECT to_char(x.work_date, 'YYYY-MM'), sum(x.hours) FROM ap_time_entries x WHERE x.tenant_id = ? AND x.work_date >= ? GROUP BY 1", rs -> { h.put(rs.getString(1), rs.getBigDecimal(2)); }, tid, from);
        List<BigDecimal> hours = months.stream().map(m -> h.getOrDefault(m, BigDecimal.ZERO)).toList();
        return new Trends(months, series, hours);
    }

    @Transactional(readOnly = true)
    public Overview overview(TenantId t) {
        List<EngagementRow> rows = jdbc.query("SELECT e.id, e.reference, e.name, e.status, "
                        + "(SELECT count(*) FROM ap_workpapers w WHERE w.tenant_id = e.tenant_id AND w.engagement_id = e.id), "
                        + "(SELECT count(*) FROM ap_workpapers w WHERE w.tenant_id = e.tenant_id AND w.engagement_id = e.id AND w.status = 'LOCKED'), "
                        + "(SELECT count(*) FROM ap_review_notes n JOIN ap_workpapers w ON w.id = n.workpaper_id AND w.tenant_id = n.tenant_id WHERE n.tenant_id = e.tenant_id AND w.engagement_id = e.id AND n.status <> 'CLEARED'), "
                        + "(SELECT count(*) FROM ap_misstatements m WHERE m.tenant_id = e.tenant_id AND m.engagement_id = e.id AND m.status = 'IDENTIFIED'), "
                        + "(SELECT count(*) FROM ap_misstatements m WHERE m.tenant_id = e.tenant_id AND m.engagement_id = e.id AND m.status = 'UNADJUSTED'), "
                        + "(SELECT count(*) FROM ap_check_items c WHERE c.tenant_id = e.tenant_id AND c.engagement_id = e.id AND c.status = 'OPEN'), "
                        + "(SELECT count(*) FROM ap_eqr_signoffs q WHERE q.tenant_id = e.tenant_id AND q.engagement_id = e.id), "
                        + "(SELECT r.status FROM ap_representations r WHERE r.tenant_id = e.tenant_id AND r.engagement_id = e.id AND r.status <> 'SUPERSEDED' ORDER BY r.version DESC LIMIT 1), "
                        + "(SELECT p.issued_on FROM ap_reports p WHERE p.tenant_id = e.tenant_id AND p.engagement_id = e.id AND p.status = 'ISSUED'), "
                        + "(SELECT f.assembled_on FROM ap_file_assembly f WHERE f.tenant_id = e.tenant_id AND f.engagement_id = e.id), "
                        + "(SELECT f.retention_until FROM ap_file_assembly f WHERE f.tenant_id = e.tenant_id AND f.engagement_id = e.id), "
                        + "(SELECT count(*) FROM ap_post_assembly_changes pc WHERE pc.tenant_id = e.tenant_id AND pc.engagement_id = e.id) "
                        + "FROM ap_engagements e WHERE e.tenant_id = ? ORDER BY e.reference",
                (rs, i) -> {
                    LocalDate issued = rs.getObject(13, LocalDate.class), assembled = rs.getObject(14, LocalDate.class);
                    FileAssemblyRules.Deadline d = FileAssemblyRules.deadline(issued, assembled, LocalDate.now());
                    return new EngagementRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getInt(9),
                            rs.getInt(10), rs.getInt(11) > 0, rs.getString(12), issued, assembled, rs.getObject(15, LocalDate.class), d.status(), d.dueDate(), rs.getInt(16));
                }, t.getValue());
        Firm firm = jdbc.query("SELECT "
                        + "(SELECT count(*) FROM ap_qm_risks r WHERE r.tenant_id = ? AND r.status = 'ACTIVE'), "
                        + "(SELECT count(*) FROM ap_qm_risks r WHERE r.tenant_id = ? AND r.status = 'ACTIVE' AND NOT EXISTS (SELECT 1 FROM ap_qm_responses s WHERE s.tenant_id = r.tenant_id AND s.risk_id = r.id AND s.status = 'ACTIVE')), "
                        + "(SELECT count(*) FROM ap_qm_responses s WHERE s.tenant_id = ? AND s.status = 'ACTIVE'), "
                        + "(SELECT count(*) FROM ap_qm_responses s WHERE s.tenant_id = ? AND s.status = 'ACTIVE' AND NOT EXISTS (SELECT 1 FROM ap_qm_checks c WHERE c.tenant_id = s.tenant_id AND c.response_id = s.id)), "
                        + "(SELECT max(c.checked_on) FROM ap_qm_checks c WHERE c.tenant_id = ?), "
                        + "(SELECT count(*) FROM ap_qm_deficiencies d WHERE d.tenant_id = ? AND d.status <> 'CLOSED'), "
                        + "(SELECT count(*) FROM ap_qm_deficiencies d WHERE d.tenant_id = ? AND d.status = 'CLOSED')",
                rs -> { rs.next(); return new Firm(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getObject(5, LocalDate.class), rs.getInt(6), rs.getInt(7)); },
                t.getValue(), t.getValue(), t.getValue(), t.getValue(), t.getValue(), t.getValue(), t.getValue());
        return new Overview(firm, rows);
    }
}
