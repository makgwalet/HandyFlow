package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The record that an engagement file was assembled, with the firm's retention date. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class FileAssemblyService {

    public record Assembly(LocalDate assembledOn, LocalDate retentionUntil, String note, OffsetDateTime recordedAt) {}
    public record Event(String action, LocalDate retentionUntil, String reason, OffsetDateTime at) {}
    public record Overview(String engagementStatus, int workpapers, int workpapersLocked, LocalDate latestReportIssued, Assembly assembly, List<Event> history,
                           FileAssemblyRules.Deadline deadline, String retentionWarning, List<Change> changes) {}
    public record Change(LocalDate madeOn, String madeBy, String description, String reason, UUID recordedBy, OffsetDateTime recordedAt) {}
    public record ChangeBody(LocalDate madeOn, String madeBy, String description, String reason) {}
    public record RecordBody(LocalDate assembledOn, LocalDate retentionUntil, String note) {}
    public record ExtendBody(LocalDate retentionUntil, String reason) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        String status = status(t, engagementId);
        Integer total = jdbc.queryForObject("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        Integer locked = jdbc.queryForObject("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND status = 'LOCKED'", Integer.class, t.getValue(), engagementId);
        List<LocalDate> issued = jdbc.query("SELECT issued_on FROM ap_reports WHERE tenant_id = ? AND engagement_id = ? AND status = 'ISSUED'", (rs, i) -> rs.getObject(1, LocalDate.class), t.getValue(), engagementId);
        List<Assembly> a = jdbc.query("SELECT assembled_on, retention_until, note, recorded_at FROM ap_file_assembly WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Assembly(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getObject(4, OffsetDateTime.class)), t.getValue(), engagementId);
        List<Event> h = jdbc.query("SELECT action, retention_until, reason, at FROM ap_file_assembly_history WHERE tenant_id = ? AND engagement_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getObject(4, OffsetDateTime.class)), t.getValue(), engagementId);
        LocalDate report = issued.isEmpty() ? null : issued.get(0);
        Assembly asm = a.isEmpty() ? null : a.get(0);
        return new Overview(status, total == null ? 0 : total, locked == null ? 0 : locked, report, asm, h,
                FileAssemblyRules.deadline(report, asm == null ? null : asm.assembledOn(), LocalDate.now()),
                asm == null ? null : FileAssemblyRules.retentionWarning(report, asm.retentionUntil()), changes(t, engagementId));
    }

    @Transactional
    public Overview record(TenantId t, UUID engagementId, RecordBody b, UUID by) {
        String status = status(t, engagementId);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-file:" + engagementId);
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_file_assembly WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        bad(FileAssemblyRules.recordProblem(status, n != null && n > 0, teamRole(t, engagementId, by), b.assembledOn(), b.retentionUntil(), b.note(), LocalDate.now()));
        jdbc.update("INSERT INTO ap_file_assembly (engagement_id, tenant_id, assembled_on, retention_until, note, recorded_by) VALUES (?,?,?,?,?,?)",
                engagementId, t.getValue(), b.assembledOn(), b.retentionUntil(), b.note().trim(), by);
        log(t, engagementId, "ASSEMBLED", b.retentionUntil(), null, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview extend(TenantId t, UUID engagementId, ExtendBody b, UUID by) {
        status(t, engagementId);
        List<LocalDate> cur = jdbc.query("SELECT retention_until FROM ap_file_assembly WHERE tenant_id = ? AND engagement_id = ?", (rs, i) -> rs.getObject(1, LocalDate.class), t.getValue(), engagementId);
        bad(FileAssemblyRules.extendProblem(!cur.isEmpty(), teamRole(t, engagementId, by), cur.isEmpty() ? null : cur.get(0), b.retentionUntil(), b.reason()));
        jdbc.update("UPDATE ap_file_assembly SET retention_until = ? WHERE tenant_id = ? AND engagement_id = ?", b.retentionUntil(), t.getValue(), engagementId);
        log(t, engagementId, "EXTENDED", b.retentionUntil(), b.reason().trim(), by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview recordChange(TenantId t, UUID engagementId, ChangeBody b, UUID by) {
        status(t, engagementId);
        List<LocalDate> asm = jdbc.query("SELECT assembled_on FROM ap_file_assembly WHERE tenant_id = ? AND engagement_id = ?", (rs, i) -> rs.getObject(1, LocalDate.class), t.getValue(), engagementId);
        bad(FileAssemblyRules.changeProblem(!asm.isEmpty(), teamRole(t, engagementId, by), asm.isEmpty() ? null : asm.get(0), b.madeOn(), b.madeBy(), b.description(), b.reason(), LocalDate.now()));
        jdbc.update("INSERT INTO ap_post_assembly_changes (tenant_id, engagement_id, made_on, made_by, description, reason, recorded_by) VALUES (?,?,?,?,?,?,?)",
                t.getValue(), engagementId, b.madeOn(), b.madeBy().trim(), b.description().trim(), b.reason().trim(), by);
        return overview(t, engagementId);
    }

    private List<Change> changes(TenantId t, UUID engagementId) {
        return jdbc.query("SELECT made_on, made_by, description, reason, recorded_by, recorded_at FROM ap_post_assembly_changes WHERE tenant_id = ? AND engagement_id = ? ORDER BY made_on, id",
                (rs, i) -> new Change(rs.getObject(1, LocalDate.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getObject(6, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    private void log(TenantId t, UUID engagementId, String action, LocalDate until, String reason, UUID by) {
        jdbc.update("INSERT INTO ap_file_assembly_history (tenant_id, engagement_id, action, retention_until, reason, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), engagementId, action, until, reason, by);
    }

    private String teamRole(TenantId t, UUID engagementId, UUID user) {
        List<String> r = jdbc.query("SELECT et.team_role FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id "
                + "WHERE et.tenant_id = ? AND et.engagement_id = ? AND m.user_id = ? AND et.active AND m.active AND et.team_role IN ('PARTNER', 'MANAGER') LIMIT 1", (rs, i) -> rs.getString(1), t.getValue(), engagementId, user);
        return r.isEmpty() ? null : r.get(0);
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
