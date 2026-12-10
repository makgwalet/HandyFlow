package za.co.handyflow.platform.auditor.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditor.application.internal.EvidenceRequestService.Actor;
import za.co.handyflow.platform.auditor.application.internal.EvidenceRequestService.Scope;
import za.co.handyflow.platform.auditor.dto.EvidenceRequestDtos.CreateRequest;
import za.co.handyflow.platform.auditor.dto.EvidenceRequestDtos.RequestView;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lets an audit firm send a request item to a linked business's evidence requests, then follow it: status, the files the business sent in answer, approve or send back.
 * It lives here because it uses the evidence-request service, which belongs to this module; the firm's own tables (engagements, request items, links) are read by SQL,
 * each limited to the firm's tenant. A firm can reach only requests it sent itself, and only while its link to the business is active, unexpired and allows requests.
 */
@Service("auditorFirmRequestBridgeService")
@RequiredArgsConstructor
public class FirmRequestBridgeService {

    public record Row(UUID pbcItemId, UUID requestId, String reference, String status, LocalDate dueDate, int timesRejected, boolean overdue, OffsetDateTime sentAt) {}
    public record TextBody(String text) {}

    private final JdbcTemplate jdbc;
    private final EvidenceRequestService requests;
    private final za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    private record Link(UUID id, UUID business, boolean allowed, String status) {}
    private record Sent(UUID bridgeId, UUID business, UUID requestId, UUID linkId) {}

    @Transactional(readOnly = true)
    public List<Row> list(TenantId firm, UUID engagementId) {
        return jdbc.query("SELECT f.pbc_item_id, r.id, r.reference, r.status, r.due_date, r.times_rejected, f.created_at FROM audit_firm_requests f "
                        + "JOIN audit_evidence_requests r ON r.id = f.request_id AND r.tenant_id = f.tenant_id WHERE f.firm_tenant_id = ? AND f.engagement_id = ? ORDER BY f.created_at",
                (rs, i) -> {
                    LocalDate due = rs.getObject(5, LocalDate.class);
                    String st = rs.getString(4);
                    boolean open = "OPEN".equals(st);
                    return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), st, due, rs.getInt(6), open && due != null && due.isBefore(LocalDate.now()), rs.getObject(7, OffsetDateTime.class));
                }, firm.getValue(), engagementId);
    }

    @Transactional
    public Row send(TenantId firm, UUID engagementId, UUID pbcItemId, UUID by) {
        UUID clientId = clientOf(firm, engagementId);
        Link link = activeLink(firm, clientId);
        List<Object[]> item = jdbc.query("SELECT title, description, due_date, status FROM ap_pbc_items WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getString(4)}, firm.getValue(), engagementId, pbcItemId);
        if (item.isEmpty()) throw new ResourceNotFoundException("RequestItem", pbcItemId.toString());
        Integer already = jdbc.queryForObject("SELECT count(*) FROM audit_firm_requests WHERE firm_tenant_id = ? AND pbc_item_id = ?", Integer.class, firm.getValue(), pbcItemId);
        String problem = FirmRequestBridgeRules.sendProblem((String) item.get(0)[3], link == null ? null : link.status(), link != null && link.allowed(), already != null && already > 0);
        if (problem != null) throw bad(problem);
        String firmName = firmName(firm);
        String title = (String) item.get(0)[0];
        RequestView made = requests.create(TenantId.of(link.business()), Scope.all(), Actor.auditor(by, firmName),
                new CreateRequest(FirmRequestBridgeRules.requestTitle(title), FirmRequestBridgeRules.requestDescription(title, (String) item.get(0)[1]), "MEDIUM", (LocalDate) item.get(0)[2], null, null));
        try {
            jdbc.update("INSERT INTO audit_firm_requests (tenant_id, firm_tenant_id, engagement_id, pbc_item_id, link_id, request_id, created_by) VALUES (?,?,?,?,?,?,?)",
                    link.business(), firm.getValue(), engagementId, pbcItemId, link.id(), made.id(), by);
        } catch (DuplicateKeyException e) {
            throw bad("This item has already been sent to the client");
        }
        return list(firm, engagementId).stream().filter(r -> r.pbcItemId().equals(pbcItemId)).findFirst().orElseThrow();
    }

    /** The request in full, with the answers sent so far. Read only while the link is active. */
    @Transactional(readOnly = true)
    public RequestView detail(TenantId firm, UUID engagementId, UUID pbcItemId) {
        Sent s = sent(firm, engagementId, pbcItemId);
        requireLink(firm, engagementId);
        return requests.detail(TenantId.of(s.business()), Scope.all(), s.requestId());
    }

    @Transactional
    public RequestView approve(TenantId firm, UUID engagementId, UUID pbcItemId, String note, UUID by) {
        Sent s = sent(firm, engagementId, pbcItemId);
        requireLink(firm, engagementId);
        String p = FirmRequestBridgeRules.noteProblem(note, false);
        if (p != null) throw bad(p);
        return requests.approve(TenantId.of(s.business()), Scope.all(), Actor.auditor(by, firmName(firm)), s.requestId(), note);
    }

    @Transactional
    public RequestView sendBack(TenantId firm, UUID engagementId, UUID pbcItemId, String why, UUID by) {
        Sent s = sent(firm, engagementId, pbcItemId);
        requireLink(firm, engagementId);
        String p = FirmRequestBridgeRules.noteProblem(why, true);
        if (p != null) throw bad(p);
        return requests.reject(TenantId.of(s.business()), Scope.all(), Actor.auditor(by, firmName(firm)), s.requestId(), why);
    }

    @Transactional
    public RequestView comment(TenantId firm, UUID engagementId, UUID pbcItemId, String text, UUID by) {
        Sent s = sent(firm, engagementId, pbcItemId);
        requireLink(firm, engagementId);
        String p = FirmRequestBridgeRules.noteProblem(text, true);
        if (p != null) throw bad(p);
        return requests.comment(TenantId.of(s.business()), Scope.all(), Actor.auditor(by, firmName(firm)), s.requestId(), text);
    }

    /** A file the business sent in answer to this request. Each download is recorded in the business's audit trail. */
    @Transactional(readOnly = true)
    public EvidenceFacade.DownloadedEvidence download(TenantId firm, UUID engagementId, UUID pbcItemId, UUID evidenceId, UUID by) {
        Sent s = sent(firm, engagementId, pbcItemId);
        requireLink(firm, engagementId);
        EvidenceFacade.DownloadedEvidence f = requests.download(TenantId.of(s.business()), Scope.all(), s.requestId(), evidenceId);
        trail.recordAs(TenantId.of(s.business()), "AUDITOR", by, firmName(firm), "FIRM_DOWNLOADED_REQUEST_FILE", "AUDIT_EVIDENCE_REQUEST", s.requestId(), Map.of(), Map.of("evidenceId", evidenceId.toString(), "fileName", String.valueOf(f.fileName())));
        return f;
    }

    // ---------------------------------------------------------------------------------------------------------------

    private Sent sent(TenantId firm, UUID engagementId, UUID pbcItemId) {
        List<Sent> r = jdbc.query("SELECT id, tenant_id, request_id, link_id FROM audit_firm_requests WHERE firm_tenant_id = ? AND engagement_id = ? AND pbc_item_id = ?",
                (rs, i) -> new Sent(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class)), firm.getValue(), engagementId, pbcItemId);
        if (r.isEmpty()) throw new ResourceNotFoundException("ClientRequest", pbcItemId.toString());
        return r.get(0);
    }

    private void requireLink(TenantId firm, UUID engagementId) {
        Link link = activeLink(firm, clientOf(firm, engagementId));
        String p = FirmRequestBridgeRules.linkProblem(link == null ? null : link.status(), link != null && link.allowed());
        if (p != null) throw bad(p);
    }

    private UUID clientOf(TenantId firm, UUID engagementId) {
        List<UUID> r = jdbc.query("SELECT client_id FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getObject(1, UUID.class), firm.getValue(), engagementId);
        if (r.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return r.get(0);
    }

    private Link activeLink(TenantId firm, UUID clientId) {
        Instant now = Instant.now();
        List<Link> r = jdbc.query("SELECT id, business_tenant_id, requests_allowed, status, expires_at FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND status = 'ACTIVE'",
                (rs, i) -> {
                    OffsetDateTime exp = rs.getObject(5, OffsetDateTime.class);
                    boolean live = exp == null || exp.toInstant().isAfter(now);
                    return new Link(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3), live ? "ACTIVE" : "EXPIRED");
                }, firm.getValue(), clientId);
        return r.isEmpty() ? null : r.get(0);
    }

    private String firmName(TenantId firm) {
        List<String> r = jdbc.query("SELECT name FROM ap_firms WHERE tenant_id = ?", (rs, i) -> rs.getString(1), firm.getValue());
        return r.isEmpty() ? "Your audit firm" : r.get(0);
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INVALID"); }
}
