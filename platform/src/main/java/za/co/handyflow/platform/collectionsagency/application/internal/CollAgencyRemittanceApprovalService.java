package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyClient;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Optional two-person remittance. With the setting off (the default) nothing changes: the existing direct
 * remittance endpoint keeps working. With it on, a remittance is requested by one person and approved by another,
 * and the bank payment reference is recorded at approval.
 */
@Service
@RequiredArgsConstructor
public class CollAgencyRemittanceApprovalService {

    private final JdbcTemplate jdbc;
    private final CollAgencyClientService clientService;
    private final CollAgencyTrustTransactionService trustService;

    public record Settings(boolean requireRemittanceApproval, boolean allowSelfApproval) {}

    public record RemittanceRequest(UUID id, UUID clientId, String status, BigDecimal expectedAmount,
                                    LocalDate remittanceDate, BigDecimal commissionRateOverride, UUID requestedBy,
                                    java.time.Instant requestedAt, UUID decidedBy, java.time.Instant decidedAt,
                                    String decisionNote, String paymentReference, UUID transactionId) {}

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        List<Settings> rows = jdbc.query(
                "SELECT require_remittance_approval, allow_self_approval FROM collagency_trust_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getBoolean(2)), tenantId.getValue());
        return rows.isEmpty() ? new Settings(false, false) : rows.get(0);
    }

    @Transactional
    public Settings saveSettings(TenantId tenantId, boolean require, boolean allowSelf) {
        jdbc.update("INSERT INTO collagency_trust_settings (tenant_id, require_remittance_approval, allow_self_approval, updated_at) "
                + "VALUES (?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET "
                + "require_remittance_approval = EXCLUDED.require_remittance_approval, "
                + "allow_self_approval = EXCLUDED.allow_self_approval, updated_at = now()",
                tenantId.getValue(), require, allowSelf);
        return new Settings(require, allowSelf);
    }

    @Transactional
    public RemittanceRequest request(TenantId tenantId, UUID clientId, LocalDate date, BigDecimal commissionOverride, UUID by) {
        CollAgencyClient client = clientService.findActive(tenantId, clientId);
        String problem = CollAgencyRemittanceRules.requestProblem(client.getTrustBalance());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "NOTHING_TO_REMIT");
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM collagency_remittance_requests WHERE tenant_id = ? AND client_id = ? AND status = 'PENDING'",
                Integer.class, tenantId.getValue(), clientId);
        if (open != null && open > 0) {
            throw new HandyFlowException("There is already a remittance waiting for approval for this client.",
                    HttpStatus.CONFLICT, "REMITTANCE_ALREADY_PENDING");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_remittance_requests (id, tenant_id, client_id, status, expected_amount, remittance_date, commission_rate_override, requested_by) "
                + "VALUES (?, ?, ?, 'PENDING', ?, ?, ?, ?)", id, tenantId.getValue(), clientId, client.getTrustBalance(),
                date != null ? date : LocalDate.now(), commissionOverride, by);
        return get(tenantId, id);
    }

    @Transactional
    public RemittanceRequest approve(TenantId tenantId, UUID requestId, String paymentReference, String selfApprovalReason, UUID by) {
        RemittanceRequest r = get(tenantId, requestId);
        CollAgencyClient client = clientService.findActive(tenantId, r.clientId());
        String problem = CollAgencyRemittanceRules.approvalProblem(r.status(), r.requestedBy(), by,
                settings(tenantId).allowSelfApproval(), selfApprovalReason, paymentReference,
                r.expectedAmount(), client.getTrustBalance());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "REMITTANCE_NOT_APPROVABLE");
        var result = trustService.processRemittance(tenantId, r.clientId(), r.remittanceDate(),
                r.commissionRateOverride(), by, paymentReference);
        boolean self = r.requestedBy() != null && r.requestedBy().equals(by);
        jdbc.update("UPDATE collagency_remittance_requests SET status = 'APPROVED', decided_by = ?, decided_at = now(), "
                + "decision_note = ?, payment_reference = ?, transaction_id = ? WHERE tenant_id = ? AND id = ?",
                by, self ? "Self-approved: " + selfApprovalReason.trim() : null, paymentReference.trim(),
                result.transaction().getId(), tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional
    public RemittanceRequest reject(TenantId tenantId, UUID requestId, String note, UUID by) {
        RemittanceRequest r = get(tenantId, requestId);
        if (!"PENDING".equals(r.status())) {
            throw new HandyFlowException("This request is already " + r.status() + ".", HttpStatus.CONFLICT, "REMITTANCE_NOT_PENDING");
        }
        jdbc.update("UPDATE collagency_remittance_requests SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? "
                + "WHERE tenant_id = ? AND id = ?", by, note, tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional(readOnly = true)
    public List<RemittanceRequest> list(TenantId tenantId, UUID clientId) {
        return jdbc.query("SELECT * FROM collagency_remittance_requests WHERE tenant_id = ? AND client_id = ? ORDER BY requested_at DESC",
                this::map, tenantId.getValue(), clientId);
    }

    @Transactional(readOnly = true)
    public RemittanceRequest get(TenantId tenantId, UUID id) {
        List<RemittanceRequest> rows = jdbc.query("SELECT * FROM collagency_remittance_requests WHERE tenant_id = ? AND id = ?",
                this::map, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("CollAgencyRemittanceRequest", id.toString());
        return rows.get(0);
    }

    private RemittanceRequest map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new RemittanceRequest(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getString("status"),
                rs.getBigDecimal("expected_amount"), rs.getObject("remittance_date", LocalDate.class),
                rs.getBigDecimal("commission_rate_override"), rs.getObject("requested_by", UUID.class),
                rs.getTimestamp("requested_at") == null ? null : rs.getTimestamp("requested_at").toInstant(),
                rs.getObject("decided_by", UUID.class),
                rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(),
                rs.getString("decision_note"), rs.getString("payment_reference"), rs.getObject("transaction_id", UUID.class));
    }
}
