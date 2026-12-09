package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyClient;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyDebtorAccount;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyTrustTransaction;
import za.co.handyflow.platform.collectionsagency.domain.repository.CollAgencyDebtorAccountRepository;
import za.co.handyflow.platform.collectionsagency.domain.repository.CollAgencyTrustTransactionRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Refund of an overpayment to the debtor. One person requests, a different person approves and gives the bank payment
 * reference (a sole user may approve their own only if the trust setting "allow self-approval" is on, with a reason).
 * Approval writes a REFUND row to the trust ledger, takes the amount off the debtor's overpaid amount and off the client's
 * trust balance. It records the payout; it does not move money and posts nothing to the general ledger.
 */
@Service
@RequiredArgsConstructor
public class CollAgencyRefundService {

    private final JdbcTemplate jdbc;
    private final CollAgencyClientService clientService;
    private final CollAgencyRemittanceApprovalService settingsService;
    private final CollAgencyDebtorAccountRepository debtorAccountRepository;
    private final CollAgencyTrustTransactionRepository trustRepository;

    public record RefundRequest(UUID id, UUID clientId, UUID debtorAccountId, String status, BigDecimal amount, String reason,
                                UUID requestedBy, Instant requestedAt, UUID decidedBy, Instant decidedAt, String decisionNote,
                                String paymentReference, UUID transactionId) {}

    @Transactional
    public RefundRequest request(TenantId tenantId, UUID debtorAccountId, BigDecimal amount, String reason, UUID by) {
        if (by == null) throw new HandyFlowException("Could not tell who is asking.", HttpStatus.UNAUTHORIZED, "NO_ACTOR");
        CollAgencyDebtorAccount account = account(tenantId, debtorAccountId);
        CollAgencyClient client = clientService.findActive(tenantId, account.getClientId());
        String problem = CollAgencyRefundRules.requestProblem(amount, account.getOverpaidAmount(), client.getTrustBalance(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "REFUND_NOT_ALLOWED");
        Integer open = jdbc.queryForObject("SELECT count(*) FROM collagency_refund_requests WHERE tenant_id = ? AND debtor_account_id = ? AND status = 'PENDING'",
                Integer.class, tenantId.getValue(), debtorAccountId);
        if (open != null && open > 0) throw new HandyFlowException("A refund for this debtor is already waiting for approval.", HttpStatus.CONFLICT, "REFUND_ALREADY_PENDING");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_refund_requests (id, tenant_id, client_id, debtor_account_id, amount, reason, requested_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), client.getId(), debtorAccountId, amount, reason.trim(), by);
        return get(tenantId, id);
    }

    @Transactional
    public RefundRequest approve(TenantId tenantId, UUID requestId, String paymentReference, String selfApprovalReason, UUID by) {
        if (by == null) throw new HandyFlowException("Could not tell who is approving.", HttpStatus.UNAUTHORIZED, "NO_ACTOR");
        RefundRequest r = lock(tenantId, requestId);
        CollAgencyDebtorAccount account = account(tenantId, r.debtorAccountId());
        CollAgencyClient client = clientService.findActive(tenantId, r.clientId());
        String problem = CollAgencyRefundRules.approvalProblem(r.status(), r.requestedBy(), by, settingsService.settings(tenantId).allowSelfApproval(),
                selfApprovalReason, paymentReference, r.amount(), account.getOverpaidAmount(), client.getTrustBalance());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "REFUND_NOT_APPROVABLE");
        boolean self = r.requestedBy() != null && r.requestedBy().equals(by);
        CollAgencyTrustTransaction txn = trustRepository.save(CollAgencyTrustTransaction.refund(tenantId.getValue(), client.getId(), account.getId(), r.amount(),
                LocalDate.now(), paymentReference.trim(), "Refunded to debtor (overpayment). " + r.reason(), by));
        account.refundOverpaid(r.amount());
        debtorAccountRepository.save(account);
        client.decreaseTrustBalance(r.amount());
        clientService.saveTrustBalanceChange(client);
        jdbc.update("UPDATE collagency_refund_requests SET status = 'APPROVED', decided_by = ?, decided_at = now(), decision_note = ?, payment_reference = ?, transaction_id = ? WHERE tenant_id = ? AND id = ?",
                by, self ? "Self-approved: " + selfApprovalReason.trim() : null, paymentReference.trim(), txn.getId(), tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional
    public RefundRequest reject(TenantId tenantId, UUID requestId, String note, UUID by) {
        RefundRequest r = lock(tenantId, requestId);
        if (!"PENDING".equals(r.status())) throw new HandyFlowException("This request is already " + r.status() + ".", HttpStatus.CONFLICT, "REFUND_NOT_PENDING");
        if (note == null || note.trim().length() < CollAgencyRefundRules.MIN_REASON) {
            throw new HandyFlowException("Give a reason for declining (at least " + CollAgencyRefundRules.MIN_REASON + " characters).", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
        jdbc.update("UPDATE collagency_refund_requests SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                by, note.trim(), tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    /** Only the person who asked can withdraw a waiting request. */
    @Transactional
    public RefundRequest cancel(TenantId tenantId, UUID requestId, UUID by) {
        RefundRequest r = lock(tenantId, requestId);
        if (!"PENDING".equals(r.status())) throw new HandyFlowException("This request is already " + r.status() + ".", HttpStatus.CONFLICT, "REFUND_NOT_PENDING");
        if (by == null || !by.equals(r.requestedBy())) throw new HandyFlowException("Only the person who asked for the refund can withdraw it.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        jdbc.update("UPDATE collagency_refund_requests SET status = 'CANCELLED', decided_by = ?, decided_at = now() WHERE tenant_id = ? AND id = ?", by, tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional(readOnly = true)
    public List<RefundRequest> forDebtor(TenantId tenantId, UUID debtorAccountId) {
        return jdbc.query("SELECT * FROM collagency_refund_requests WHERE tenant_id = ? AND debtor_account_id = ? ORDER BY requested_at DESC", this::map, tenantId.getValue(), debtorAccountId);
    }

    @Transactional(readOnly = true)
    public List<RefundRequest> pending(TenantId tenantId) {
        return jdbc.query("SELECT * FROM collagency_refund_requests WHERE tenant_id = ? AND status = 'PENDING' ORDER BY requested_at", this::map, tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public RefundRequest get(TenantId tenantId, UUID id) {
        List<RefundRequest> rows = jdbc.query("SELECT * FROM collagency_refund_requests WHERE tenant_id = ? AND id = ?", this::map, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("CollAgencyRefundRequest", id.toString());
        return rows.get(0);
    }

    private RefundRequest lock(TenantId tenantId, UUID id) {
        List<RefundRequest> rows = jdbc.query("SELECT * FROM collagency_refund_requests WHERE tenant_id = ? AND id = ? FOR UPDATE", this::map, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("CollAgencyRefundRequest", id.toString());
        return rows.get(0);
    }

    private CollAgencyDebtorAccount account(TenantId tenantId, UUID id) {
        return debtorAccountRepository.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("CollAgencyDebtorAccount", id.toString()));
    }

    private RefundRequest map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new RefundRequest(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getObject("debtor_account_id", UUID.class),
                rs.getString("status"), rs.getBigDecimal("amount"), rs.getString("reason"), rs.getObject("requested_by", UUID.class),
                rs.getTimestamp("requested_at") == null ? null : rs.getTimestamp("requested_at").toInstant(), rs.getObject("decided_by", UUID.class),
                rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getString("decision_note"),
                rs.getString("payment_reference"), rs.getObject("transaction_id", UUID.class));
    }
}
