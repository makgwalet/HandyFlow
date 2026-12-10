package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Who opened a workpaper and who downloaded a report. A failure to write the log never stops the person reading. Every query is limited to the firm. */
@Slf4j
@Service("auditPracticeAccessLogService")
@RequiredArgsConstructor
public class AccessLogService {

    public record Entry(long id, UUID userId, String userName, UUID engagementId, String engagementReference, String entityType, UUID entityId, String action, String source, OffsetDateTime at) {}

    private final JdbcTemplate jdbc;

    /** Records that a workpaper was opened. Repeat opens by the same person within a few minutes are one entry. Best effort. */
    @Transactional
    public void recordView(TenantId t, UUID userId, UUID engagementId, UUID workpaperId) {
        try {
            jdbc.update("INSERT INTO ap_access_log (tenant_id, user_id, engagement_id, entity_type, entity_id, action, source) "
                            + "SELECT ?, ?, ?, 'WORKPAPER', ?, 'VIEW', 'SERVER' "
                            + "WHERE EXISTS (SELECT 1 FROM ap_engagements WHERE id = ? AND tenant_id = ?) "
                            + "AND NOT EXISTS (SELECT 1 FROM ap_access_log WHERE tenant_id = ? AND user_id = ? AND entity_type = 'WORKPAPER' AND entity_id = ? AND action = 'VIEW' "
                            + "AND logged_at > now() - make_interval(mins => ?))",
                    t.getValue(), userId, engagementId, workpaperId, engagementId, t.getValue(), t.getValue(), userId, workpaperId, AccessLogRules.REPEAT_MINUTES);
        } catch (RuntimeException e) {
            log.warn("Could not write the audit practice access log: {}", e.getMessage());
        }
    }

    /** Records a download the browser reports. The engagement is optional (the firm-wide reports have none). */
    @Transactional
    public void recordExport(TenantId t, UUID userId, String entityType, UUID engagementId) {
        String problem = AccessLogRules.exportProblem(entityType);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
        if (engagementId != null) {
            Integer found = jdbc.queryForObject("SELECT count(*) FROM ap_engagements WHERE id = ? AND tenant_id = ?", Integer.class, engagementId, t.getValue());
            if (found == null || found == 0) throw new HandyFlowException("Engagement not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        jdbc.update("INSERT INTO ap_access_log (tenant_id, user_id, engagement_id, entity_type, action, source) VALUES (?, ?, ?, ?, 'EXPORT', 'CLIENT')",
                t.getValue(), userId, engagementId, entityType);
    }

    /** Records that the server built an engagement file export. Not best effort: the file is not handed over unless this is written. */
    @Transactional
    public void recordFileExport(TenantId t, UUID userId, UUID engagementId) {
        jdbc.update("INSERT INTO ap_access_log (tenant_id, user_id, engagement_id, entity_type, action, source) SELECT ?, ?, ?, 'ENGAGEMENT_FILE', 'EXPORT', 'SERVER' "
                + "WHERE EXISTS (SELECT 1 FROM ap_engagements WHERE id = ? AND tenant_id = ?)", t.getValue(), userId, engagementId, engagementId, t.getValue());
    }

    /** Records that a stored evidence file was downloaded. Not best effort: the file is not released unless this is written. */
    @Transactional
    public void recordEvidenceFileOpen(TenantId t, UUID userId, UUID engagementId, UUID fileId) {
        jdbc.update("INSERT INTO ap_access_log (tenant_id, user_id, engagement_id, entity_type, entity_id, action, source) SELECT ?, ?, ?, 'EVIDENCE_FILE', ?, 'VIEW', 'SERVER' "
                + "WHERE EXISTS (SELECT 1 FROM ap_engagements WHERE id = ? AND tenant_id = ?)", t.getValue(), userId, engagementId, fileId, engagementId, t.getValue());
    }

    /** Newest first. With an engagement, only its entries; without, every entry of the firm. */
    @Transactional(readOnly = true)
    public List<Entry> list(TenantId t, UUID engagementId, Integer limit) {
        int n = AccessLogRules.limit(limit);
        org.springframework.jdbc.core.RowMapper<Entry> map = (rs, i) -> new Entry(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getObject(10, OffsetDateTime.class));
        if (engagementId == null) {
            return jdbc.query("SELECT l.id, l.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), l.engagement_id, e.reference, l.entity_type, l.entity_id, l.action, l.source, l.logged_at "
                    + "FROM ap_access_log l LEFT JOIN users u ON u.id = l.user_id LEFT JOIN ap_engagements e ON e.id = l.engagement_id AND e.tenant_id = l.tenant_id "
                    + "WHERE l.tenant_id = ? ORDER BY l.logged_at DESC, l.id DESC LIMIT ?", map, t.getValue(), n);
        }
        return jdbc.query("SELECT l.id, l.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), l.engagement_id, e.reference, l.entity_type, l.entity_id, l.action, l.source, l.logged_at "
                + "FROM ap_access_log l LEFT JOIN users u ON u.id = l.user_id LEFT JOIN ap_engagements e ON e.id = l.engagement_id AND e.tenant_id = l.tenant_id "
                + "WHERE l.tenant_id = ? AND l.engagement_id = ? ORDER BY l.logged_at DESC, l.id DESC LIMIT ?", map, t.getValue(), engagementId, n);
    }
}
