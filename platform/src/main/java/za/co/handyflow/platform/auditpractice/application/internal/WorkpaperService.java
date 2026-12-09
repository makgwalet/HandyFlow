package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Workpapers: prepared by one person, reviewed by another, then locked; with review notes. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class WorkpaperService {

    public record Row(UUID id, String ref, String title, String fsCaption, UUID stepId, String status, int openNotes, OffsetDateTime updatedAt) {}
    public record Note(UUID id, int seq, String note, String status, UUID raisedBy, OffsetDateTime raisedAt, String response, UUID respondedBy, UUID clearedBy) {}
    public record Detail(UUID id, String ref, String title, String body, String fsCaption, UUID stepId, String status, UUID preparedBy, OffsetDateTime preparedAt,
                         UUID reviewedBy, OffsetDateTime reviewedAt, UUID lockedBy, OffsetDateTime lockedAt, List<Note> notes) {}
    public record NewBody(String title, String body, String fsCaption, UUID stepId, UUID templateId) {}
    public record EditBody(String title, String body, String fsCaption, UUID stepId) {}
    public record MoveBody(String status, String note) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Row> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT w.id, w.seq, w.title, w.fs_caption, w.step_id, w.status, "
                        + "(SELECT count(*) FROM ap_review_notes n WHERE n.tenant_id = w.tenant_id AND n.workpaper_id = w.id AND n.status = 'OPEN'), w.updated_at "
                        + "FROM ap_workpapers w WHERE w.tenant_id = ? AND w.engagement_id = ? ORDER BY w.seq",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), String.format("WP-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getInt(7),
                        rs.getObject(8, OffsetDateTime.class)), t.getValue(), engagementId);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        List<Detail> d = jdbc.query("SELECT id, seq, title, body, fs_caption, step_id, status, prepared_by, prepared_at, reviewed_by, reviewed_at, locked_by, locked_at "
                        + "FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Detail(rs.getObject(1, UUID.class), String.format("WP-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7),
                        rs.getObject(8, UUID.class), rs.getObject(9, OffsetDateTime.class), rs.getObject(10, UUID.class), rs.getObject(11, OffsetDateTime.class), rs.getObject(12, UUID.class),
                        rs.getObject(13, OffsetDateTime.class), null), t.getValue(), engagementId, id);
        if (d.isEmpty()) throw new ResourceNotFoundException("Workpaper", id.toString());
        Detail w = d.get(0);
        List<Note> notes = jdbc.query("SELECT id, seq, note, status, raised_by, raised_at, response, responded_by, cleared_by FROM ap_review_notes WHERE tenant_id = ? AND workpaper_id = ? ORDER BY seq",
                (rs, i) -> new Note(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getObject(6, OffsetDateTime.class), rs.getString(7),
                        rs.getObject(8, UUID.class), rs.getObject(9, UUID.class)), t.getValue(), id);
        return new Detail(w.id(), w.ref(), w.title(), w.body(), w.fsCaption(), w.stepId(), w.status(), w.preparedBy(), w.preparedAt(), w.reviewedBy(), w.reviewedAt(), w.lockedBy(), w.lockedAt(), notes);
    }

    /** Starts a workpaper, optionally from the published version of a workpaper template (copied as it is now). */
    @Transactional
    public Detail create(TenantId t, UUID engagementId, NewBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(WorkpaperRules.teamProblem(teamRole(t, engagementId, by)));
        String body = b.body() == null ? "" : b.body();
        UUID versionId = null;
        if (b.templateId() != null) {
            List<Object[]> v = jdbc.query("SELECT v.id, v.body, t.kind FROM ap_method_versions v JOIN ap_method_templates t ON t.id = v.template_id AND t.tenant_id = v.tenant_id "
                            + "WHERE v.tenant_id = ? AND v.template_id = ? AND v.status = 'PUBLISHED'", (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)}, t.getValue(), b.templateId());
            if (v.isEmpty()) throw new HandyFlowException("That template has no published version", HttpStatus.BAD_REQUEST, "INVALID");
            if (!"WORKPAPER".equals(v.get(0)[2])) throw new HandyFlowException("Only a workpaper template can start a workpaper", HttpStatus.BAD_REQUEST, "INVALID");
            versionId = (UUID) v.get(0)[0];
            if (body.isBlank()) body = v.get(0)[1] == null ? "" : (String) v.get(0)[1];
        }
        bad(WorkpaperRules.contentProblem(b.title(), body));
        stepCheck(t, engagementId, b.stepId());
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-workpaper:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_workpapers (id, tenant_id, engagement_id, seq, title, body, fs_caption, step_id, template_version_id, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.title().trim(), body, blank(b.fsCaption()), b.stepId(), versionId, by);
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail edit(TenantId t, UUID engagementId, UUID id, EditBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(WorkpaperRules.teamProblem(teamRole(t, engagementId, by)));
        bad(WorkpaperRules.editProblem(wpStatus(t, engagementId, id)));
        bad(WorkpaperRules.contentProblem(b.title(), b.body()));
        stepCheck(t, engagementId, b.stepId());
        jdbc.update("UPDATE ap_workpapers SET title = ?, body = ?, fs_caption = ?, step_id = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.title().trim(), b.body() == null ? "" : b.body(), blank(b.fsCaption()), b.stepId(), t.getValue(), engagementId, id);
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail move(TenantId t, UUID engagementId, UUID id, MoveBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Detail w = detail(t, engagementId, id);
        int open = w.notes().stream().filter(n -> "OPEN".equals(n.status())).toList().size();
        int uncleared = w.notes().stream().filter(n -> !"CLEARED".equals(n.status())).toList().size();
        bad(WorkpaperRules.moveProblem(w.status(), b.status(), w.body(), b.note(), by, w.preparedBy(), w.reviewedBy(), teamRole(t, engagementId, by), open, uncleared));
        switch (b.status()) {
            case "PREPARED" -> jdbc.update("UPDATE ap_workpapers SET status = 'PREPARED', prepared_by = ?, prepared_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), id);
            case "REVIEWED" -> jdbc.update("UPDATE ap_workpapers SET status = 'REVIEWED', reviewed_by = ?, reviewed_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), id);
            case "LOCKED" -> jdbc.update("UPDATE ap_workpapers SET status = 'LOCKED', locked_by = ?, locked_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), id);
            default -> {
                jdbc.update("UPDATE ap_workpapers SET status = 'DRAFT', prepared_by = NULL, prepared_at = NULL, reviewed_by = NULL, reviewed_at = NULL, updated_at = now() WHERE tenant_id = ? AND id = ?", t.getValue(), id);
                // The reason goes on record as a review note, so the preparer sees it and the history keeps it.
                int next = nextNote(t, id);
                jdbc.update("INSERT INTO ap_review_notes (tenant_id, workpaper_id, seq, note, raised_by) VALUES (?,?,?,?,?)", t.getValue(), id, next, "Returned to the preparer: " + b.note().trim(), by);
            }
        }
        return detail(t, engagementId, id);
    }

    @Transactional
    public List<Row> remove(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        String st = wpStatus(t, engagementId, id);
        int notes = count("SELECT count(*) FROM ap_review_notes WHERE tenant_id = ? AND workpaper_id = ?", t.getValue(), id);
        bad(WorkpaperRules.removeProblem(st, notes));
        jdbc.update("DELETE FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), engagementId, id);
        return list(t, engagementId);
    }

    // ---- review notes ----

    @Transactional
    public Detail raise(TenantId t, UUID engagementId, UUID id, String note, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(WorkpaperRules.raiseProblem(wpStatus(t, engagementId, id), note, teamRole(t, engagementId, by)));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-note:" + id);
        jdbc.update("INSERT INTO ap_review_notes (tenant_id, workpaper_id, seq, note, raised_by) VALUES (?,?,?,?,?)", t.getValue(), id, nextNote(t, id), note.trim(), by);
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail respond(TenantId t, UUID engagementId, UUID id, UUID noteId, String response, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        wpStatus(t, engagementId, id);
        Object[] n = note(t, id, noteId);
        bad(WorkpaperRules.respondProblem((String) n[0], response, teamRole(t, engagementId, by)));
        jdbc.update("UPDATE ap_review_notes SET status = 'ANSWERED', response = ?, responded_by = ?, responded_at = now() WHERE tenant_id = ? AND workpaper_id = ? AND id = ?", response.trim(), by, t.getValue(), id, noteId);
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail clear(TenantId t, UUID engagementId, UUID id, UUID noteId, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        wpStatus(t, engagementId, id);
        Object[] n = note(t, id, noteId);
        bad(WorkpaperRules.clearProblem((String) n[0], n[1], by));
        jdbc.update("UPDATE ap_review_notes SET status = 'CLEARED', cleared_by = ?, cleared_at = now() WHERE tenant_id = ? AND workpaper_id = ? AND id = ?", by, t.getValue(), id, noteId);
        return detail(t, engagementId, id);
    }

    // ---- helpers ----

    private Object[] note(TenantId t, UUID workpaperId, UUID noteId) {
        List<Object[]> n = jdbc.query("SELECT status, raised_by FROM ap_review_notes WHERE tenant_id = ? AND workpaper_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class)}, t.getValue(), workpaperId, noteId);
        if (n.isEmpty()) throw new ResourceNotFoundException("Review note", noteId.toString());
        return n.get(0);
    }

    private int nextNote(TenantId t, UUID workpaperId) {
        return count("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_review_notes WHERE tenant_id = ? AND workpaper_id = ?", t.getValue(), workpaperId);
    }

    /** The user's place on the engagement team: a reviewing role if they hold one, otherwise any role; null if not on the team. */
    private String teamRole(TenantId t, UUID engagementId, UUID user) {
        List<String> roles = jdbc.query("SELECT et.team_role FROM ap_engagement_team et JOIN ap_members m ON m.id = et.member_id AND m.tenant_id = et.tenant_id "
                + "WHERE et.tenant_id = ? AND et.engagement_id = ? AND et.active AND m.active AND m.user_id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId, user);
        for (String r : roles) if (WorkpaperRules.REVIEWER_TEAM_ROLES.contains(r)) return r;
        return roles.isEmpty() ? null : roles.get(0);
    }

    private void stepCheck(TenantId t, UUID engagementId, UUID stepId) {
        if (stepId != null && count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, stepId) == 0)
            throw new HandyFlowException("That programme step is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
    }

    private String wpStatus(TenantId t, UUID engagementId, UUID id) {
        List<String> s = jdbc.query("SELECT status FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Workpaper", id.toString());
        return s.get(0);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
