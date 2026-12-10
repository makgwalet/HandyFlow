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

/**
 * The business's side of release to client: read what its audit firms have sent, acknowledge receipt, and switch receiving off for a link.
 * Deliberately NOT in the firm-scope scan: it reads the firm's releases by the business's own tenant. Every statement is limited to the business.
 */
@Service("auditPracticeBusinessReleaseService")
@RequiredArgsConstructor
public class BusinessReleaseService {

    public record Item(UUID id, String firmName, String clientName, String kind, String title, int version, OffsetDateTime releasedAt, OffsetDateTime acknowledgedAt, String acknowledgedNote) {}
    public record Document(Item item, String body) {}
    public record AckBody(String note) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Item> list(TenantId business) {
        return jdbc.query("SELECT r.id, f.name, c.name, r.kind, r.title, r.source_version, r.released_at, r.acknowledged_at, r.acknowledged_note FROM ap_client_releases r "
                        + "JOIN ap_firms f ON f.tenant_id = r.tenant_id JOIN ap_clients c ON c.id = r.client_id AND c.tenant_id = r.tenant_id WHERE r.business_tenant_id = ? ORDER BY r.released_at DESC",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getObject(7, OffsetDateTime.class), rs.getObject(8, OffsetDateTime.class), rs.getString(9)),
                business.getValue());
    }

    @Transactional(readOnly = true)
    public Document read(TenantId business, UUID id) {
        List<Document> r = jdbc.query("SELECT r.id, f.name, c.name, r.kind, r.title, r.source_version, r.released_at, r.acknowledged_at, r.acknowledged_note, r.body FROM ap_client_releases r "
                        + "JOIN ap_firms f ON f.tenant_id = r.tenant_id JOIN ap_clients c ON c.id = r.client_id AND c.tenant_id = r.tenant_id WHERE r.business_tenant_id = ? AND r.id = ?",
                (rs, i) -> new Document(new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getObject(7, OffsetDateTime.class), rs.getObject(8, OffsetDateTime.class), rs.getString(9)), rs.getString(10)),
                business.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Release", id.toString());
        return r.get(0);
    }

    @Transactional
    public List<Item> acknowledge(TenantId business, UUID id, String note, UUID by) {
        Document d = read(business, id);
        String n = note == null || note.isBlank() ? null : note.trim();
        String problem = ReleaseRules.ackProblem(d.item().acknowledgedAt() != null, n);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
        jdbc.update("UPDATE ap_client_releases SET acknowledged_by = ?, acknowledged_at = now(), acknowledged_note = ? WHERE business_tenant_id = ? AND id = ? AND acknowledged_at IS NULL", by, n, business.getValue(), id);
        return list(business);
    }

    /** Lets the business stop (or resume) receiving documents through one of its links. Only an active link can be changed. */
    @Transactional
    public void allow(TenantId business, UUID linkId, boolean allowed) {
        int n = jdbc.update("UPDATE ap_client_links SET releases_allowed = ? WHERE business_tenant_id = ? AND id = ? AND status = 'ACTIVE'", allowed, business.getValue(), linkId);
        if (n == 0) throw new ResourceNotFoundException("Link", linkId.toString());
    }

    /** Lets the business stop (or resume) receiving evidence requests from a linked firm. Only an active link can be changed. */
    @Transactional
    public void allowRequests(TenantId business, UUID linkId, boolean allowed) {
        int n = jdbc.update("UPDATE ap_client_links SET requests_allowed = ? WHERE business_tenant_id = ? AND id = ? AND status = 'ACTIVE'", allowed, business.getValue(), linkId);
        if (n == 0) throw new ResourceNotFoundException("Link", linkId.toString());
    }
}
