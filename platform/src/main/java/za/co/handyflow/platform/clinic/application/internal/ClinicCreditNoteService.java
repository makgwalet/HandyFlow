package za.co.handyflow.platform.clinic.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Patient credit notes (patch 1008, CLINIC-DEC-005): a credit note reduces what a patient owes on one visit. Recorded in a table nobody can
 * edit. It never changes what the scheme owes, and nothing is posted to the books from here (the practice's accountant records the
 * matching entry). Money the patient has already paid on the visit stays paid; if they have paid more than is now owed, the extra shows as
 * paid over the balance and can be handed back with a refund.
 */
@Slf4j
@Service
public class ClinicCreditNoteService {

    private final JdbcTemplate jdbc;

    public ClinicCreditNoteService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record CreditNote(UUID id, int number, String label, UUID patientId, UUID claimId, BigDecimal amount, String reason, UUID issuedBy, Instant issuedAt) {}

    /** One credit note of this practice, or a "not found". */
    @Transactional(readOnly = true)
    public CreditNote get(TenantId tenant, UUID id) {
        List<CreditNote> r = jdbc.query("SELECT id, number, patient_id, claim_id, amount, reason, issued_by, issued_at FROM clinic_credit_notes WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new CreditNote((UUID) rs.getObject(1), rs.getInt(2), CreditNoteRules.label(rs.getInt(2)), (UUID) rs.getObject(3), (UUID) rs.getObject(4),
                        rs.getBigDecimal(5), rs.getString(6), (UUID) rs.getObject(7), rs.getTimestamp(8).toInstant()), tenant.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Credit note", id.toString());
        return r.get(0);
    }

    /** What was credited, and when (a date only is needed for a statement's period). */
    public record Credited(BigDecimal amount, Instant issuedAt) {}

    /** A request for a credit note. Nothing on the account changes until a second person approves it (patch 1022). */
    public record Request(UUID id, UUID patientId, String patientName, UUID claimId, BigDecimal amount, String reason, UUID requestedBy, Instant requestedAt,
                          String status, UUID decidedBy, Instant decidedAt, String decisionNote, UUID creditNoteId, String creditNoteLabel) {}

    private static final String REQUEST_SELECT = "SELECT r.id, r.patient_id, p.full_name, r.claim_id, r.amount, r.reason, r.requested_by, r.requested_at, r.status, r.decided_by, r.decided_at, "
            + "r.decision_note, r.credit_note_id, k.number FROM clinic_credit_note_requests r JOIN clinic_patients p ON p.id = r.patient_id AND p.tenant_id = r.tenant_id "
            + "LEFT JOIN clinic_credit_notes k ON k.id = r.credit_note_id AND k.tenant_id = r.tenant_id ";

    private static Request request(java.sql.ResultSet rs) throws java.sql.SQLException {
        Integer number = (Integer) rs.getObject(14);
        return new Request((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), rs.getBigDecimal(5), rs.getString(6), (UUID) rs.getObject(7),
                rs.getTimestamp(8).toInstant(), rs.getString(9), (UUID) rs.getObject(10), rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toInstant(), rs.getString(12),
                (UUID) rs.getObject(13), number == null ? null : CreditNoteRules.label(number));
    }

    /**
     * Asks for a credit note. Checks the visit and the amount now (less what is already waiting), writes a request and nothing else: the account,
     * the statement and the outstanding list do not change until a different person approves it.
     */
    @Transactional
    public Request request(TenantId tenant, UUID claimId, BigDecimal amount, String rawReason, UUID by) {
        if (by == null) throw new IllegalStateException("Sign in again: the person who asks for this must be known");
        if (claimId == null) throw new IllegalArgumentException("Choose the visit.");
        String reason = CreditNoteRules.reason(rawReason);
        UUID t = tenant.getValue();
        List<Object[]> c = jdbc.query("SELECT patient_id, patient_portion, status FROM clinic_claims WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Object[]{rs.getObject(1), rs.getBigDecimal(2), rs.getString(3)}, claimId, t);
        if (c.isEmpty()) throw new ResourceNotFoundException("Visit", claimId.toString());
        UUID patientId = (UUID) c.get(0)[0];
        String status = (String) c.get(0)[2];
        if ("REJECTED".equals(status) || "VOIDED".equals(status) || "DRAFT".equals(status))
            throw new IllegalArgumentException("A credit note can only be asked for on a visit that has been billed and is not rejected or voided.");
        jdbc.query("SELECT id FROM clinic_patients WHERE tenant_id = ? AND id = ? FOR UPDATE", (rs, i) -> rs.getObject(1), t, patientId);
        BigDecimal already = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM clinic_credit_notes WHERE tenant_id = ? AND claim_id = ?", BigDecimal.class, t, claimId);
        BigDecimal waiting = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM clinic_credit_note_requests WHERE tenant_id = ? AND claim_id = ? AND status = 'PENDING'", BigDecimal.class, t, claimId);
        BigDecimal a = CreditNoteRules.checkAmount(amount, CreditNoteRules.askable((BigDecimal) c.get(0)[1], already, waiting));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO clinic_credit_note_requests (id, tenant_id, patient_id, claim_id, amount, reason, requested_by) VALUES (?,?,?,?,?,?,?)", id, t, patientId, claimId, a, reason, by);
        audit(t, by, "CLINIC_CREDIT_NOTE_REQUESTED", "CLINIC_CREDIT_NOTE_REQUEST", id, "{\"claimId\":\"" + claimId + "\",\"amount\":" + a.toPlainString() + "}");
        log.warn("PATIENT CREDIT NOTE REQUESTED request={} claim={} amount={} tenant={} by={}", id, claimId, a, tenant, by);
        return getRequest(tenant, id);
    }

    /**
     * Approves a request: a different person, then the credit note is issued exactly as before (numbered, never edited). The amount is checked again
     * against what is left on the visit now, because other credit notes may have been approved since it was asked for.
     */
    @Transactional
    public CreditNote approve(TenantId tenant, UUID requestId, UUID approver) {
        UUID t = tenant.getValue();
        Request r = lockPending(t, requestId);
        String problem = CreditNoteRules.secondPersonProblem(r.requestedBy(), approver);
        if (problem != null) throw new org.springframework.security.access.AccessDeniedException(problem);
        CreditNote note = issueNow(tenant, r.claimId(), r.amount(), r.reason(), r.requestedBy(), approver);
        jdbc.update("UPDATE clinic_credit_note_requests SET status = 'APPROVED', decided_by = ?, decided_at = now(), credit_note_id = ? WHERE id = ? AND tenant_id = ? AND status = 'PENDING'",
                approver, note.id(), requestId, t);
        audit(t, approver, "CLINIC_CREDIT_NOTE_APPROVED", "CLINIC_CREDIT_NOTE_REQUEST", requestId, "{\"creditNoteId\":\"" + note.id() + "\",\"number\":" + note.number() + "}");
        log.warn("PATIENT CREDIT NOTE APPROVED request={} note={} tenant={} by={}", requestId, note.id(), tenant, approver);
        return note;
    }

    /** Turns a request down, with a reason. A different person; nothing on the account changes. */
    @Transactional
    public Request reject(TenantId tenant, UUID requestId, UUID decider, String rawNote) {
        UUID t = tenant.getValue();
        Request r = lockPending(t, requestId);
        String problem = CreditNoteRules.secondPersonProblem(r.requestedBy(), decider);
        if (problem != null) throw new org.springframework.security.access.AccessDeniedException(problem);
        String note = CreditNoteRules.decisionNote(rawNote);
        jdbc.update("UPDATE clinic_credit_note_requests SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ? AND tenant_id = ? AND status = 'PENDING'", decider, note, requestId, t);
        audit(t, decider, "CLINIC_CREDIT_NOTE_REJECTED", "CLINIC_CREDIT_NOTE_REQUEST", requestId, "{}");
        log.warn("PATIENT CREDIT NOTE TURNED DOWN request={} tenant={} by={}", requestId, tenant, decider);
        return getRequest(tenant, requestId);
    }

    /** The person who asked takes the request back. */
    @Transactional
    public Request withdraw(TenantId tenant, UUID requestId, UUID by) {
        UUID t = tenant.getValue();
        Request r = lockPending(t, requestId);
        if (by == null || !by.equals(r.requestedBy())) throw new org.springframework.security.access.AccessDeniedException("Only the person who asked for it can take it back.");
        jdbc.update("UPDATE clinic_credit_note_requests SET status = 'WITHDRAWN', decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ? AND status = 'PENDING'", by, requestId, t);
        audit(t, by, "CLINIC_CREDIT_NOTE_WITHDRAWN", "CLINIC_CREDIT_NOTE_REQUEST", requestId, "{}");
        return getRequest(tenant, requestId);
    }

    /** Requests of this practice, newest first; one status or all, one patient or all. */
    @Transactional(readOnly = true)
    public List<Request> requests(TenantId tenant, String status, UUID patientId) {
        if (status != null && !List.of("PENDING", "APPROVED", "REJECTED", "WITHDRAWN").contains(status)) throw new IllegalArgumentException("Unknown state.");
        return jdbc.query(REQUEST_SELECT + "WHERE r.tenant_id = ? AND (?::varchar IS NULL OR r.status = ?) AND (?::uuid IS NULL OR r.patient_id = ?) ORDER BY r.requested_at DESC LIMIT 200",
                (rs, i) -> request(rs), tenant.getValue(), status, status, patientId, patientId);
    }

    @Transactional(readOnly = true)
    public Request getRequest(TenantId tenant, UUID id) {
        List<Request> r = jdbc.query(REQUEST_SELECT + "WHERE r.tenant_id = ? AND r.id = ?", (rs, i) -> request(rs), tenant.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Credit note request", id.toString());
        return r.get(0);
    }

    private Request lockPending(UUID tenantId, UUID id) {
        List<Request> r = jdbc.query(REQUEST_SELECT + "WHERE r.tenant_id = ? AND r.id = ? FOR UPDATE OF r", (rs, i) -> request(rs), tenantId, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Credit note request", id.toString());
        if (!"PENDING".equals(r.get(0).status())) throw new IllegalStateException("This request has already been decided.");
        return r.get(0);
    }

    /** Issues the credit note. Locks the patient so two people cannot credit the same visit past what is left. Only an approval calls this. */
    private CreditNote issueNow(TenantId tenant, UUID claimId, BigDecimal amount, String rawReason, UUID by, UUID approvedBy) {
        String reason = CreditNoteRules.reason(rawReason);
        UUID t = tenant.getValue();
        List<Object[]> c = jdbc.query("SELECT patient_id, patient_portion, status FROM clinic_claims WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Object[]{rs.getObject(1), rs.getBigDecimal(2), rs.getString(3)}, claimId, t);
        if (c.isEmpty()) throw new ResourceNotFoundException("Visit", claimId.toString());
        UUID patientId = (UUID) c.get(0)[0];
        String status = (String) c.get(0)[2];
        if ("REJECTED".equals(status) || "VOIDED".equals(status) || "DRAFT".equals(status))
            throw new IllegalArgumentException("A credit note can only be issued on a visit that has been billed and is not rejected or voided.");
        jdbc.query("SELECT id FROM clinic_patients WHERE tenant_id = ? AND id = ? FOR UPDATE", (rs, i) -> rs.getObject(1), t, patientId);
        BigDecimal already = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM clinic_credit_notes WHERE tenant_id = ? AND claim_id = ?", BigDecimal.class, t, claimId);
        BigDecimal a = CreditNoteRules.checkAmount(amount, CreditNoteRules.creditable((BigDecimal) c.get(0)[1], already));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", (rs, i) -> rs.getObject(1), "clinic-credit-note:" + t);
        int number = jdbc.queryForObject("SELECT COALESCE(MAX(number), 0) + 1 FROM clinic_credit_notes WHERE tenant_id = ?", Integer.class, t);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO clinic_credit_notes (id, tenant_id, number, patient_id, claim_id, amount, reason, issued_by, approved_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t, number, patientId, claimId, a, reason, by, approvedBy);
        audit(t, approvedBy, "CLINIC_PATIENT_CREDIT_NOTE", "CLINIC_CREDIT_NOTE", id, "{\"claimId\":\"" + claimId + "\",\"amount\":" + a.toPlainString() + ",\"number\":" + number + "}");
        log.warn("PATIENT CREDIT NOTE note={} claim={} amount={} tenant={} askedBy={} approvedBy={}", id, claimId, a, tenant, by, approvedBy);
        return new CreditNote(id, number, CreditNoteRules.label(number), patientId, claimId, a, reason, by, Instant.now());
    }

    /** A patient's credit notes, newest first. */
    @Transactional(readOnly = true)
    public List<CreditNote> forPatient(TenantId tenant, UUID patientId) {
        return jdbc.query("SELECT id, number, patient_id, claim_id, amount, reason, issued_by, issued_at FROM clinic_credit_notes WHERE tenant_id = ? AND patient_id = ? ORDER BY issued_at DESC, number DESC",
                (rs, i) -> new CreditNote((UUID) rs.getObject(1), rs.getInt(2), CreditNoteRules.label(rs.getInt(2)), (UUID) rs.getObject(3), (UUID) rs.getObject(4),
                        rs.getBigDecimal(5), rs.getString(6), (UUID) rs.getObject(7), rs.getTimestamp(8).toInstant()), tenant.getValue(), patientId);
    }

    /** What has been credited on each of a patient's visits. */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> creditedByClaim(UUID tenantId, UUID patientId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT claim_id, SUM(amount) FROM clinic_credit_notes WHERE tenant_id = ? AND patient_id = ? GROUP BY claim_id",
                rs -> { out.put((UUID) rs.getObject(1), rs.getBigDecimal(2)); }, tenantId, patientId);
        return out;
    }

    /** What has been credited to each patient of the practice (the outstanding list). */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> creditedByPatient(UUID tenantId) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT k.patient_id, SUM(k.amount) FROM clinic_credit_notes k JOIN clinic_claims c ON c.id = k.claim_id AND c.tenant_id = k.tenant_id "
                + "WHERE k.tenant_id = ? AND c.status NOT IN ('REJECTED','VOIDED') GROUP BY k.patient_id",
                rs -> { out.put((UUID) rs.getObject(1), rs.getBigDecimal(2)); }, tenantId);
        return out;
    }

    /** Each credit note of a patient with its time, for a statement's period. */
    @Transactional(readOnly = true)
    public List<Credited> creditedForPatient(UUID tenantId, UUID patientId) {
        return jdbc.query("SELECT k.amount, k.issued_at FROM clinic_credit_notes k JOIN clinic_claims c ON c.id = k.claim_id AND c.tenant_id = k.tenant_id "
                + "WHERE k.tenant_id = ? AND k.patient_id = ? AND c.status NOT IN ('REJECTED','VOIDED') ORDER BY k.issued_at",
                (rs, i) -> new Credited(rs.getBigDecimal(1), rs.getTimestamp(2).toInstant()), tenantId, patientId);
    }

    private void audit(UUID tenant, UUID actor, String action, String itemType, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?, ?::jsonb)",
                tenant, actor, name, action, itemType, itemId, json);
    }
}
