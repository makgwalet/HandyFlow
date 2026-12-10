package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Management representation letters of an engagement: the firm's own text, versioned, with management's answer recorded. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class RepresentationService {

    public record Rep(UUID id, int version, String body, String status, LocalDate requestedOn, LocalDate signedOn, String signedByName, String signedByTitle,
                      String signedReference, String declinedReason) {}
    public record Body(String body) {}
    public record RequestedBody(LocalDate requestedOn) {}
    public record ReceivedBody(LocalDate signedOn, String signedByName, String signedByTitle, String signedReference) {}
    public record DeclinedBody(String reason) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Rep> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT id, version, body, status, requested_on, signed_on, signed_by_name, signed_by_title, signed_reference, declined_reason "
                        + "FROM ap_representations WHERE tenant_id = ? AND engagement_id = ? ORDER BY version DESC",
                (rs, i) -> new Rep(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class),
                        rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10)), t.getValue(), engagementId);
    }

    @Transactional
    public List<Rep> create(TenantId t, UUID engagementId, String body, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(RepresentationRules.bodyProblem(body));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-rep:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM ap_representations WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        try {
            jdbc.update("INSERT INTO ap_representations (tenant_id, engagement_id, version, body, created_by) VALUES (?,?,?,?,?)", t.getValue(), engagementId, next, body.trim(), by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("A representation letter is already in progress; answer it or remove the draft first", HttpStatus.CONFLICT, "CONFLICT");
        }
        return list(t, engagementId);
    }

    @Transactional
    public List<Rep> edit(TenantId t, UUID engagementId, UUID id, String body) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Rep r = one(t, engagementId, id);
        bad(RepresentationRules.editProblem(r.status()));
        bad(RepresentationRules.bodyProblem(body));
        jdbc.update("UPDATE ap_representations SET body = ? WHERE tenant_id = ? AND id = ?", body.trim(), t.getValue(), id);
        return list(t, engagementId);
    }

    @Transactional
    public List<Rep> remove(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Rep r = one(t, engagementId, id);
        bad(RepresentationRules.editProblem(r.status()));
        jdbc.update("DELETE FROM ap_representations WHERE tenant_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), id);
        return list(t, engagementId);
    }

    /** Fixes the text and records that it went to management. An earlier received letter becomes superseded. */
    @Transactional
    public List<Rep> request(TenantId t, UUID engagementId, UUID id, LocalDate on, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Rep r = one(t, engagementId, id);
        bad(RepresentationRules.requestProblem(r.status(), on, LocalDate.now()));
        jdbc.update("UPDATE ap_representations SET status = 'SUPERSEDED', superseded_at = now() WHERE tenant_id = ? AND engagement_id = ? AND status IN ('RECEIVED', 'DECLINED')", t.getValue(), engagementId);
        jdbc.update("UPDATE ap_representations SET status = 'REQUESTED', requested_by = ?, requested_on = ? WHERE tenant_id = ? AND id = ?", by, on, t.getValue(), id);
        return list(t, engagementId);
    }

    @Transactional
    public List<Rep> received(TenantId t, UUID engagementId, UUID id, ReceivedBody b) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Rep r = one(t, engagementId, id);
        bad(RepresentationRules.receivedProblem(r.status(), r.requestedOn(), b.signedOn(), b.signedByName(), LocalDate.now()));
        jdbc.update("UPDATE ap_representations SET status = 'RECEIVED', signed_on = ?, signed_by_name = ?, signed_by_title = ?, signed_reference = ? WHERE tenant_id = ? AND id = ?",
                b.signedOn(), b.signedByName().trim(), blank(b.signedByTitle()), blank(b.signedReference()), t.getValue(), id);
        return list(t, engagementId);
    }

    @Transactional
    public List<Rep> declined(TenantId t, UUID engagementId, UUID id, String reason) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Rep r = one(t, engagementId, id);
        bad(RepresentationRules.declinedProblem(r.status(), reason));
        jdbc.update("UPDATE ap_representations SET status = 'DECLINED', declined_reason = ? WHERE tenant_id = ? AND id = ?", reason.trim(), t.getValue(), id);
        return list(t, engagementId);
    }

    private Rep one(TenantId t, UUID engagementId, UUID id) {
        return list(t, engagementId).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Representation letter", id.toString()));
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
