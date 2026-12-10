package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * What a linked client has chosen to share with its auditors, read by the firm through an active link.
 * The link must be active and inside its access period on every read. Only items the business has itself shared are read: live shares for evidence and control exceptions, and findings marked shared,
 * and only those shared with every auditor of the business (not ones limited to another engagement). Each read is recorded on the link so the business can see it.
 * Metadata only: files are not downloaded here.
 */
@Service("auditPracticeClientSharedService")
@RequiredArgsConstructor
public class ClientSharedService {

    public record Evidence(UUID id, String fileName, String evidenceType, long sizeBytes, String reason, OffsetDateTime sharedAt) {}
    public record ControlItem(UUID id, String controlType, String severity, String description, String status, String reason, OffsetDateTime sharedAt) {}
    public record Finding(UUID id, String title, String severity, String status, String recommendation, String managementResponse, OffsetDateTime sharedAt) {}
    public record Shared(boolean linked, OffsetDateTime accessUntil, List<Evidence> evidence, List<ControlItem> exceptions, List<Finding> findings) {}

    private final JdbcTemplate jdbc;

    @Transactional
    public Shared read(TenantId firm, UUID clientId, UUID by) {
        List<Object[]> link = jdbc.query("SELECT id, business_tenant_id, expires_at FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND status = 'ACTIVE' AND expires_at > ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, OffsetDateTime.class)}, firm.getValue(), clientId, Timestamp.from(Instant.now()));
        if (link.isEmpty()) {
            Integer c = jdbc.queryForObject("SELECT count(*) FROM ap_clients WHERE tenant_id = ? AND id = ?", Integer.class, firm.getValue(), clientId);
            if (c == null || c == 0) throw new ResourceNotFoundException("Client", clientId.toString());
            return new Shared(false, null, List.of(), List.of(), List.of());
        }
        UUID linkId = (UUID) link.get(0)[0];
        UUID biz = (UUID) link.get(0)[1];
        List<Evidence> ev = jdbc.query("SELECT e.id, e.file_name, e.evidence_type, e.file_size_bytes, s.reason, s.shared_at FROM audit_shares s JOIN evidence e ON e.id = s.item_id AND e.tenant_id = s.tenant_id "
                        + "WHERE s.tenant_id = ? AND s.item_type = 'EVIDENCE' AND s.withdrawn_at IS NULL AND s.engagement_id IS NULL ORDER BY s.shared_at DESC",
                (rs, i) -> new Evidence(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class)), biz);
        List<ControlItem> ex = jdbc.query("SELECT x.id, x.control_type, x.severity, x.description, x.status, s.reason, s.shared_at FROM audit_shares s JOIN control_exceptions x ON x.id = s.item_id AND x.tenant_id = s.tenant_id "
                        + "WHERE s.tenant_id = ? AND s.item_type = 'CONTROL_EXCEPTION' AND s.withdrawn_at IS NULL AND s.engagement_id IS NULL ORDER BY s.shared_at DESC",
                (rs, i) -> new ControlItem(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, OffsetDateTime.class)), biz);
        List<Finding> fi = jdbc.query("SELECT f.id, f.title, f.severity, f.status, f.recommendation, f.management_response, f.shared_at FROM audit_findings f WHERE f.tenant_id = ? AND f.external_visibility = 'SHARED' ORDER BY f.shared_at DESC",
                (rs, i) -> new Finding(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, OffsetDateTime.class)), biz);
        jdbc.update("INSERT INTO ap_client_link_events (tenant_id, link_id, action, side, by_user) VALUES (?,?,?,?,?)", firm.getValue(), linkId, "VIEWED", "FIRM", by);
        return new Shared(true, (OffsetDateTime) link.get(0)[2], ev, ex, fi);
    }
}
