package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.debtcollection.domain.model.DebtCollectionCase;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Settlement offers: a debtor pays a lower amount in full and final settlement, approved by a different supervisor. This records the
 * authority and tracks payment toward the agreed amount. It does not change the case balance, post anything or write anything off;
 * when the terms are met a supervisor still decides whether to write off the rest, through the normal write-off.
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    public static final String PERMISSION = "DEBTCOLLECTION_ADMIN";

    private final JdbcTemplate jdbc;
    private final DebtCollectionCaseService caseService;
    private final SeparationOfDutiesChecker duties;

    public record Offer(UUID id, UUID caseId, String status, BigDecimal outstandingAtOffer, BigDecimal offeredAmount, BigDecimal discountAmount, BigDecimal discountPercent,
                        LocalDate validUntil, String reason, UUID requestedBy, Instant requestedAt, UUID decidedBy, Instant decidedAt, String decisionNote,
                        String progress, BigDecimal paidSinceApproval, BigDecimal stillToPay) {}
    public record PendingRow(Offer offer, String caseNumber, String debtorName) {}

    private static final String COLS = "id, case_id, status, outstanding_at_offer, offered_amount, valid_until, reason, requested_by, requested_at, decided_by, decided_at, decision_note";

    @Transactional
    public Offer request(TenantId tenantId, UUID caseId, BigDecimal offered, LocalDate validUntil, String reason, UUID actor, LocalDate today) {
        requireActor(actor);
        DebtCollectionCase c = caseService.get(tenantId, caseId);
        String problem = SettlementRules.requestProblem(c.getStatus(), c.getTotalOutstanding(), offered, validUntil, today, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "SETTLEMENT_INVALID");
        Integer live = jdbc.queryForObject("SELECT count(*) FROM debtcollection_settlement_offers WHERE tenant_id = ? AND case_id = ? AND status IN ('PENDING', 'APPROVED')",
                Integer.class, tenantId.getValue(), caseId);
        if (live != null && live > 0) throw new HandyFlowException("This case already has a settlement offer that is waiting or approved. Cancel or close it first.", HttpStatus.CONFLICT, "SETTLEMENT_ALREADY_LIVE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO debtcollection_settlement_offers (id, tenant_id, case_id, outstanding_at_offer, offered_amount, valid_until, reason, requested_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), caseId, c.getTotalOutstanding(), offered, java.sql.Date.valueOf(validUntil), reason.trim(), actor);
        return get(tenantId, id, today);
    }

    @Transactional
    public Offer approve(TenantId tenantId, UUID id, String note, UUID actor, LocalDate today) {
        requireActor(actor);
        Offer o = lock(tenantId, id, today);
        DebtCollectionCase c = caseService.get(tenantId, o.caseId());
        String problem = SettlementRules.approvalProblem(o.status(), c.getStatus(), o.validUntil(), today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SETTLEMENT_NOT_APPROVABLE");
        duties.require(tenantId, PERMISSION, o.requestedBy(), actor, "The person who made this offer cannot approve it. Ask another supervisor.",
                "DC_SETTLEMENT", o.caseId(), "approved their own settlement offer of R" + o.offeredAmount() + " on case " + c.getCaseNumber());
        jdbc.update("UPDATE debtcollection_settlement_offers SET status = 'APPROVED', decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                actor, blank(note), tenantId.getValue(), id);
        return get(tenantId, id, today);
    }

    @Transactional
    public Offer reject(TenantId tenantId, UUID id, String note, UUID actor, LocalDate today) {
        requireActor(actor);
        Offer o = lock(tenantId, id, today);
        String problem = SettlementRules.rejectProblem(o.status(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SETTLEMENT_NOT_REJECTABLE");
        jdbc.update("UPDATE debtcollection_settlement_offers SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                actor, note.trim(), tenantId.getValue(), id);
        return get(tenantId, id, today);
    }

    @Transactional
    public Offer cancel(TenantId tenantId, UUID id, UUID actor, LocalDate today) {
        requireActor(actor);
        Offer o = lock(tenantId, id, today);
        if (!"PENDING".equals(o.status())) throw new HandyFlowException("This offer is already " + o.status() + ".", HttpStatus.CONFLICT, "SETTLEMENT_NOT_PENDING");
        if (!actor.equals(o.requestedBy())) throw new AccessDeniedException("Only the person who made the offer can cancel it.");
        jdbc.update("UPDATE debtcollection_settlement_offers SET status = 'CANCELLED', decided_by = ?, decided_at = now() WHERE tenant_id = ? AND id = ?", actor, tenantId.getValue(), id);
        return get(tenantId, id, today);
    }

    /** Ends an approved offer (terms met, expired, or withdrawn) so another can be made. */
    @Transactional
    public Offer close(TenantId tenantId, UUID id, String note, UUID actor, LocalDate today) {
        requireActor(actor);
        Offer o = lock(tenantId, id, today);
        String problem = SettlementRules.closeProblem(o.status());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SETTLEMENT_NOT_CLOSABLE");
        jdbc.update("UPDATE debtcollection_settlement_offers SET status = 'CLOSED', decision_note = COALESCE(?, decision_note) WHERE tenant_id = ? AND id = ?", blank(note), tenantId.getValue(), id);
        return get(tenantId, id, today);
    }

    @Transactional(readOnly = true)
    public List<Offer> forCase(TenantId tenantId, UUID caseId, LocalDate today) {
        return jdbc.query("SELECT " + COLS + " FROM debtcollection_settlement_offers WHERE tenant_id = ? AND case_id = ? ORDER BY requested_at DESC",
                (rs, i) -> map(tenantId, rs, today), tenantId.getValue(), caseId);
    }

    @Transactional(readOnly = true)
    public List<PendingRow> pending(TenantId tenantId, LocalDate today) {
        return jdbc.query("SELECT o.id, o.case_id, o.status, o.outstanding_at_offer, o.offered_amount, o.valid_until, o.reason, o.requested_by, o.requested_at, o.decided_by, o.decided_at, o.decision_note, c.case_number, c.debtor_name "
                        + "FROM debtcollection_settlement_offers o JOIN debtcollection_cases c ON c.id = o.case_id AND c.tenant_id = o.tenant_id "
                        + "WHERE o.tenant_id = ? AND o.status = 'PENDING' ORDER BY o.requested_at",
                (rs, i) -> new PendingRow(map(tenantId, rs, today), rs.getString("case_number"), rs.getString("debtor_name")), tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public Offer get(TenantId tenantId, UUID id, LocalDate today) {
        List<Offer> rows = jdbc.query("SELECT " + COLS + " FROM debtcollection_settlement_offers WHERE tenant_id = ? AND id = ?", (rs, i) -> map(tenantId, rs, today), tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("SettlementOffer", id.toString());
        return rows.get(0);
    }

    private Offer lock(TenantId tenantId, UUID id, LocalDate today) {
        List<Offer> rows = jdbc.query("SELECT " + COLS + " FROM debtcollection_settlement_offers WHERE tenant_id = ? AND id = ? FOR UPDATE", (rs, i) -> map(tenantId, rs, today), tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("SettlementOffer", id.toString());
        return rows.get(0);
    }

    /** Payments recorded on the case since approval, less reversals. Reads the recovery ledger; writes nothing. */
    private BigDecimal paidSince(TenantId tenantId, UUID caseId, Instant approvedAt) {
        BigDecimal v = jdbc.queryForObject("SELECT COALESCE(SUM(CASE WHEN entry_type = 'PAYMENT' THEN amount WHEN entry_type = 'REVERSAL' THEN -amount ELSE 0 END), 0) "
                + "FROM debtcollection_recovery_entries WHERE tenant_id = ? AND case_id = ? AND created_at >= ?", BigDecimal.class,
                tenantId.getValue(), caseId, java.sql.Timestamp.from(approvedAt));
        return v == null || v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    private Offer map(TenantId tenantId, java.sql.ResultSet rs, LocalDate today) throws java.sql.SQLException {
        String status = rs.getString("status");
        BigDecimal out = rs.getBigDecimal("outstanding_at_offer"), offered = rs.getBigDecimal("offered_amount");
        LocalDate until = rs.getDate("valid_until").toLocalDate();
        java.sql.Timestamp decided = rs.getTimestamp("decided_at");
        UUID caseId = rs.getObject("case_id", UUID.class);
        BigDecimal paid = "APPROVED".equals(status) && decided != null ? paidSince(tenantId, caseId, decided.toInstant()) : null;
        SettlementRules.Progress pr = SettlementRules.progress(status, offered, paid, until, today);
        return new Offer(rs.getObject("id", UUID.class), caseId, status, out, offered, out.subtract(offered), SettlementRules.discountPercent(out, offered), until, rs.getString("reason"),
                rs.getObject("requested_by", UUID.class), rs.getTimestamp("requested_at") == null ? null : rs.getTimestamp("requested_at").toInstant(),
                rs.getObject("decided_by", UUID.class), decided == null ? null : decided.toInstant(), rs.getString("decision_note"),
                "APPROVED".equals(status) ? pr.name() : null, paid, "APPROVED".equals(status) ? SettlementRules.stillToPay(offered, paid) : null);
    }

    private static void requireActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
