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

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The firm's side of release to client: send a copy of an issued document to the client's linked business. The copy is a snapshot; workpapers are never released.
 * Every statement is limited to the firm's tenant.
 */
@Service("auditPracticeReleaseService")
@RequiredArgsConstructor
public class ReleaseService {

    public record Released(UUID id, String kind, String title, int sourceVersion, OffsetDateTime releasedAt, OffsetDateTime acknowledgedAt, String acknowledgedNote) {}
    public record Available(String kind, String label, UUID sourceId, int version, String status) {}
    public record Overview(List<Released> released, List<Available> available, String notReleasableBecause) {}
    public record ReleaseBody(String kind, UUID sourceId) {}

    private final JdbcTemplate jdbc;

    private record Eng(UUID clientId, String name) {}
    private record Link(UUID id, UUID business, boolean allowed, String status) {}

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        Eng e = engagement(t, engagementId);
        List<Released> released = jdbc.query("SELECT id, kind, title, source_version, released_at, acknowledged_at, acknowledged_note FROM ap_client_releases WHERE tenant_id = ? AND engagement_id = ? ORDER BY released_at DESC",
                (rs, i) -> new Released(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getObject(5, OffsetDateTime.class), rs.getObject(6, OffsetDateTime.class), rs.getString(7)),
                t.getValue(), engagementId);
        Link link = activeLink(t, e.clientId());
        String why = ReleaseRules.linkProblem(link == null ? null : link.status(), link != null && link.allowed());
        List<Available> available = new ArrayList<>();
        if (why == null) {
            available.addAll(jdbc.query("SELECT l.id, l.version, l.status FROM ap_engagement_letters l WHERE l.tenant_id = ? AND l.engagement_id = ? AND l.status IN ('ISSUED', 'SIGNED') "
                            + "AND NOT EXISTS (SELECT 1 FROM ap_client_releases r WHERE r.tenant_id = l.tenant_id AND r.kind = 'ENGAGEMENT_LETTER' AND r.source_id = l.id) ORDER BY l.version",
                    (rs, i) -> new Available("ENGAGEMENT_LETTER", ReleaseRules.label("ENGAGEMENT_LETTER"), rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3)), t.getValue(), engagementId));
            available.addAll(jdbc.query("SELECT l.id, l.version, l.status FROM ap_representations l WHERE l.tenant_id = ? AND l.engagement_id = ? AND l.status = 'REQUESTED' "
                            + "AND NOT EXISTS (SELECT 1 FROM ap_client_releases r WHERE r.tenant_id = l.tenant_id AND r.kind = 'REPRESENTATION_LETTER' AND r.source_id = l.id) ORDER BY l.version",
                    (rs, i) -> new Available("REPRESENTATION_LETTER", ReleaseRules.label("REPRESENTATION_LETTER"), rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3)), t.getValue(), engagementId));
            available.addAll(jdbc.query("SELECT l.id, l.version, l.status FROM ap_reports l WHERE l.tenant_id = ? AND l.engagement_id = ? AND l.status = 'ISSUED' "
                            + "AND NOT EXISTS (SELECT 1 FROM ap_client_releases r WHERE r.tenant_id = l.tenant_id AND r.kind = 'AUDIT_REPORT' AND r.source_id = l.id) ORDER BY l.version",
                    (rs, i) -> new Available("AUDIT_REPORT", ReleaseRules.label("AUDIT_REPORT"), rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3)), t.getValue(), engagementId));
        }
        return new Overview(released, available, why);
    }

    /** Takes a snapshot of the document and sends it to the client's business. A document goes once; a new version is a new release. */
    @Transactional
    public Overview release(TenantId t, UUID engagementId, ReleaseBody b, UUID by) {
        if (b == null || b.kind() == null || b.sourceId() == null) throw bad("Choose which document to release");
        Eng e = engagement(t, engagementId);
        Link link = activeLink(t, e.clientId());
        String why = ReleaseRules.linkProblem(link == null ? null : link.status(), link != null && link.allowed());
        if (why != null) throw bad(why);
        List<Object[]> src = switch (b.kind()) {
            case "ENGAGEMENT_LETTER" -> jdbc.query("SELECT version, status, body FROM ap_engagement_letters WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getString(3)}, t.getValue(), engagementId, b.sourceId());
            case "REPRESENTATION_LETTER" -> jdbc.query("SELECT version, status, body FROM ap_representations WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getString(3)}, t.getValue(), engagementId, b.sourceId());
            case "AUDIT_REPORT" -> jdbc.query("SELECT version, status, body FROM ap_reports WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getString(3)}, t.getValue(), engagementId, b.sourceId());
            default -> throw bad("Choose which document to release");
        };
        if (src.isEmpty()) throw new ResourceNotFoundException("Document", b.sourceId().toString());
        int version = (Integer) src.get(0)[0];
        String problem = ReleaseRules.sourceProblem(b.kind(), (String) src.get(0)[1]);
        if (problem != null) throw bad(problem);
        try {
            jdbc.update("INSERT INTO ap_client_releases (tenant_id, client_id, engagement_id, link_id, business_tenant_id, kind, source_id, source_version, title, body, released_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    t.getValue(), e.clientId(), engagementId, link.id(), link.business(), b.kind(), b.sourceId(), version, ReleaseRules.title(b.kind(), version, e.name()), (String) src.get(0)[2], by);
        } catch (DuplicateKeyException dup) {
            throw bad("This document has already been released");
        }
        return overview(t, engagementId);
    }

    private Eng engagement(TenantId t, UUID id) {
        List<Eng> r = jdbc.query("SELECT client_id, name FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> new Eng(rs.getObject(1, UUID.class), rs.getString(2)), t.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Engagement", id.toString());
        return r.get(0);
    }

    private Link activeLink(TenantId t, UUID clientId) {
        Instant now = Instant.now();
        List<Link> r = jdbc.query("SELECT id, business_tenant_id, releases_allowed, status, expires_at FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND status = 'ACTIVE'",
                (rs, i) -> {
                    OffsetDateTime exp = rs.getObject(5, OffsetDateTime.class);
                    return new Link(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3), ClientLinkRules.effective(rs.getString(4), exp == null ? null : exp.toInstant(), now));
                }, t.getValue(), clientId);
        return r.isEmpty() ? null : r.get(0);
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INVALID"); }
}
