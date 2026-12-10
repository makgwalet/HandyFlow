package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The firm's request list for the client and the index of evidence received. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class PbcService {

    public record Evidence(UUID id, UUID pbcId, UUID stepId, String title, String description, String source, String fileName, String fileRef, LocalDate receivedOn) {}
    public record Item(UUID id, String ref, String title, String description, String fsCaption, String requestedFrom, LocalDate dueDate, String status, boolean overdue,
                       String lastNote, List<Evidence> evidence) {}
    public record Overview(List<Item> items, List<Evidence> otherEvidence, int open, int overdue) {}
    public record ItemBody(String title, String description, String fsCaption, String requestedFrom, LocalDate dueDate) {}
    public record MoveBody(String status, String note) {}
    public record EvidenceBody(UUID pbcId, UUID stepId, String title, String description, String source, String fileName, String fileRef, LocalDate receivedOn) {}
    public record Event(String fromStatus, String toStatus, String note, UUID byUser, OffsetDateTime at) {}

    private final JdbcTemplate jdbc;

    private static LocalDate today() { return BusinessTime.today(BusinessTime.DEFAULT_ZONE, Instant.now()); }

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        LocalDate today = today();
        List<Evidence> all = jdbc.query("SELECT id, pbc_id, step_id, title, description, source, file_name, file_ref, received_on FROM ap_evidence WHERE tenant_id = ? AND engagement_id = ? ORDER BY received_on, created_at",
                (rs, i) -> new Evidence(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getObject(9, LocalDate.class)), t.getValue(), engagementId);
        List<Item> items = new ArrayList<>();
        int open = 0, overdue = 0;
        for (Object[] r : jdbc.query("SELECT i.id, i.seq, i.title, i.description, i.fs_caption, i.requested_from, i.due_date, i.status, "
                        + "(SELECT h.note FROM ap_pbc_history h WHERE h.tenant_id = i.tenant_id AND h.item_id = i.id ORDER BY h.at DESC, h.id DESC LIMIT 1) "
                        + "FROM ap_pbc_items i WHERE i.tenant_id = ? AND i.engagement_id = ? ORDER BY i.seq",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getString(8), rs.getString(9)},
                t.getValue(), engagementId)) {
            UUID id = (UUID) r[0];
            String st = (String) r[7];
            boolean od = PbcRules.overdue(st, (LocalDate) r[6], today);
            if (!"ACCEPTED".equals(st) && !"NOT_AVAILABLE".equals(st)) open++;
            if (od) overdue++;
            items.add(new Item(id, String.format("PBC-%03d", (Integer) r[1]), (String) r[2], (String) r[3], (String) r[4], (String) r[5], (LocalDate) r[6], st, od, (String) r[8],
                    all.stream().filter(e -> id.equals(e.pbcId())).toList()));
        }
        return new Overview(items, all.stream().filter(e -> e.pbcId() == null).toList(), open, overdue);
    }

    @Transactional
    public Overview addItem(TenantId t, UUID engagementId, ItemBody b, UUID by) {
        bad(PbcRules.openProblem(status(t, engagementId)));
        bad(PbcRules.itemProblem(b.title(), b.description(), b.dueDate()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-pbc:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_pbc_items WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_pbc_items (id, tenant_id, engagement_id, seq, title, description, fs_caption, requested_from, due_date, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.title().trim(), blank(b.description()), blank(b.fsCaption()), blank(b.requestedFrom()), b.dueDate(), by);
        history(t, id, null, "REQUESTED", null, by);
        return overview(t, engagementId);
    }

    /** Wording, caption, contact and due date can be changed while the request is still only requested. */
    @Transactional
    public Overview editItem(TenantId t, UUID engagementId, UUID itemId, ItemBody b) {
        bad(PbcRules.openProblem(status(t, engagementId)));
        bad(PbcRules.itemProblem(b.title(), b.description(), b.dueDate()));
        String st = itemStatus(t, engagementId, itemId);
        if (!"REQUESTED".equals(st)) throw new HandyFlowException("Only a request that is still waiting can be reworded", HttpStatus.CONFLICT, "STATE");
        jdbc.update("UPDATE ap_pbc_items SET title = ?, description = ?, fs_caption = ?, requested_from = ?, due_date = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.title().trim(), blank(b.description()), blank(b.fsCaption()), blank(b.requestedFrom()), b.dueDate(), t.getValue(), engagementId, itemId);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview move(TenantId t, UUID engagementId, UUID itemId, MoveBody b, UUID by) {
        bad(PbcRules.openProblem(status(t, engagementId)));
        String from = itemStatus(t, engagementId, itemId);
        int ev = count("SELECT count(*) FROM ap_evidence WHERE tenant_id = ? AND pbc_id = ?", t.getValue(), itemId);
        bad(PbcRules.moveProblem(from, b.status(), b.note(), ev));
        jdbc.update("UPDATE ap_pbc_items SET status = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?", b.status(), t.getValue(), engagementId, itemId);
        history(t, itemId, from, b.status(), blank(b.note()), by);
        return overview(t, engagementId);
    }

    @Transactional(readOnly = true)
    public List<Event> history(TenantId t, UUID engagementId, UUID itemId) {
        itemStatus(t, engagementId, itemId);
        return jdbc.query("SELECT from_status, to_status, note, by_user, at FROM ap_pbc_history WHERE tenant_id = ? AND item_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, OffsetDateTime.class)), t.getValue(), itemId);
    }

    // ---- evidence ----

    @Transactional
    public Overview addEvidence(TenantId t, UUID engagementId, EvidenceBody b, UUID by) {
        bad(PbcRules.openProblem(status(t, engagementId)));
        bad(PbcRules.evidenceProblem(b.title(), b.source() == null ? "CLIENT" : b.source(), b.fileName(), b.fileRef(), b.description(), b.receivedOn(), today()));
        if (b.pbcId() != null) itemStatus(t, engagementId, b.pbcId());
        if (b.stepId() != null && count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.stepId()) == 0)
            throw new HandyFlowException("That programme step is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
        jdbc.update("INSERT INTO ap_evidence (tenant_id, engagement_id, pbc_id, step_id, title, description, source, file_name, file_ref, received_on, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                t.getValue(), engagementId, b.pbcId(), b.stepId(), b.title().trim(), blank(b.description()), b.source() == null ? "CLIENT" : b.source(), blank(b.fileName()), blank(b.fileRef()), b.receivedOn(), by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview removeEvidence(TenantId t, UUID engagementId, UUID evidenceId) {
        bad(PbcRules.openProblem(status(t, engagementId)));
        List<String> st = jdbc.query("SELECT COALESCE(i.status, '') FROM ap_evidence e LEFT JOIN ap_pbc_items i ON i.id = e.pbc_id AND i.tenant_id = e.tenant_id WHERE e.tenant_id = ? AND e.engagement_id = ? AND e.id = ?",
                (rs, i) -> rs.getString(1), t.getValue(), engagementId, evidenceId);
        if (st.isEmpty()) throw new ResourceNotFoundException("Evidence", evidenceId.toString());
        bad(PbcRules.evidenceRemoveProblem(st.get(0)));
        if (count("SELECT count(*) FROM ap_evidence_files WHERE tenant_id = ? AND evidence_id = ?", t.getValue(), evidenceId) > 0)
            throw new HandyFlowException("This evidence has stored files, which cannot be deleted", HttpStatus.CONFLICT, "HAS_FILES");
        jdbc.update("DELETE FROM ap_evidence WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, evidenceId);
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private void history(TenantId t, UUID itemId, String from, String to, String note, UUID by) {
        jdbc.update("INSERT INTO ap_pbc_history (tenant_id, item_id, from_status, to_status, note, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), itemId, from, to, note, by);
    }

    private String itemStatus(TenantId t, UUID engagementId, UUID itemId) {
        List<String> s = jdbc.query("SELECT status FROM ap_pbc_items WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId, itemId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Request", itemId.toString());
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
