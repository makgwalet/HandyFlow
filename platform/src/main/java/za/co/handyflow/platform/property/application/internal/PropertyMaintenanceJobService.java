package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.MaintenanceJobRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Contractors, quotes, approval within the owner's limit, completion and recharge for a maintenance request (PR-25). */
@Service
@RequiredArgsConstructor
public class PropertyMaintenanceJobService {

    public record Contractor(UUID id, String name, String trade, String email, String phone, String vatNumber, boolean active) {}
    public record ContractorRequest(String name, String trade, String email, String phone, String vatNumber) {}
    public record Job(UUID id, UUID requestId, UUID contractorId, String contractor, String status, String note, BigDecimal quoteExcl, BigDecimal quoteVat,
                      BigDecimal finalExcl, BigDecimal finalVat, String invoiceRef, String rechargeTo, OffsetDateTime rechargedAt, boolean needsHigherApproval, BigDecimal ownerLimit) {}
    public record QuoteRequest(BigDecimal amountExcl, BigDecimal vat, String note) {}
    public record CompleteRequest(BigDecimal amountExcl, BigDecimal vat, String invoiceRef) {}

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final PropertyOwnerService owners;
    private final za.co.handyflow.platform.shared.SeparationOfDutiesChecker separation;

    // ── Contractors ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Contractor> contractors(TenantId t, boolean activeOnly) {
        return jdbc.query("SELECT id, name, trade, email, phone, vat_number, active FROM property_contractors WHERE tenant_id = ?" + (activeOnly ? " AND active" : "") + " ORDER BY name",
                (rs, i) -> new Contractor(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7)), t.getValue());
    }

    @Transactional
    public Contractor addContractor(TenantId t, ContractorRequest r) {
        if (r.name() == null || r.name().trim().length() < 2) throw bad("Give the contractor's name.", "NAME");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO property_contractors (id, tenant_id, name, trade, email, phone, vat_number) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, t.getValue(), r.name().trim(), blank(r.trade()), blank(r.email()), blank(r.phone()), blank(r.vatNumber()));
        return contractors(t, false).stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void setActive(TenantId t, UUID id, boolean active) {
        if (jdbc.update("UPDATE property_contractors SET active = ? WHERE id = ? AND tenant_id = ?", active, id, t.getValue()) == 0) throw new ResourceNotFoundException("Contractor", id.toString());
    }

    @Transactional(readOnly = true)
    public BigDecimal getOwnerLimit(TenantId t, UUID ownerId) {
        List<BigDecimal> r = jdbc.query("SELECT spend_limit FROM property_owners WHERE id = ? AND tenant_id = ?", (rs, i) -> rs.getBigDecimal(1), ownerId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Owner", ownerId.toString());
        return r.get(0);
    }

    /** What an owner allows to be spent on one job (including VAT) without an approver. Empty clears it. */
    @Transactional
    public void setOwnerLimit(TenantId t, UUID ownerId, BigDecimal limit) {
        if (limit != null && limit.signum() < 0) throw bad("The limit cannot be negative.", "LIMIT");
        if (jdbc.update("UPDATE property_owners SET spend_limit = ? WHERE id = ? AND tenant_id = ?", limit, ownerId, t.getValue()) == 0) throw new ResourceNotFoundException("Owner", ownerId.toString());
    }

    // ── Jobs ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Job> jobs(TenantId t, UUID requestId) {
        request(t, requestId);
        BigDecimal limit = ownerLimit(t, requestId);
        return jdbc.query("""
                SELECT j.id, j.request_id, j.contractor_id, c.name, j.status, j.note, j.quote_excl, j.quote_vat, j.final_excl, j.final_vat, j.invoice_ref, j.recharge_to, j.recharged_at
                  FROM maintenance_jobs j JOIN property_contractors c ON c.id = j.contractor_id WHERE j.request_id = ? AND j.tenant_id = ? ORDER BY j.created_at""",
                (rs, i) -> {
                    BigDecimal q = rs.getBigDecimal(7), qv = rs.getBigDecimal(8);
                    boolean higher = q != null && !MaintenanceJobRules.withinLimit(q.add(qv == null ? BigDecimal.ZERO : qv), limit);
                    return new Job(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), q, qv,
                            rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getString(11), rs.getString(12), rs.getObject(13, OffsetDateTime.class), higher, limit);
                }, requestId, t.getValue());
    }

    @Transactional
    public List<Job> appoint(TenantId t, UUID requestId, UUID contractorId, String note, UUID user) {
        request(t, requestId);
        Boolean active = jdbc.queryForList("SELECT active FROM property_contractors WHERE id = ? AND tenant_id = ?", Boolean.class, contractorId, t.getValue()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Contractor", contractorId.toString()));
        if (!active) throw bad("That contractor is switched off.", "CONTRACTOR_OFF");
        try {
            jdbc.update("INSERT INTO maintenance_jobs (id, tenant_id, request_id, contractor_id, note, appointed_by) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t.getValue(), requestId, contractorId, blank(note), user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("That contractor is already on this request.", HttpStatus.CONFLICT, "JOB_EXISTS");
        }
        return jobs(t, requestId);
    }

    @Transactional
    public List<Job> quote(TenantId t, UUID requestId, UUID jobId, QuoteRequest q) {
        Map<String, Object> j = job(t, requestId, jobId);
        if (!MaintenanceJobRules.canMove((String) j.get("status"), "QUOTED")) throw bad("A quote can no longer be recorded on this job.", "JOB_STATE");
        if (q.amountExcl() == null || q.amountExcl().signum() <= 0) throw bad("The quote must be more than zero.", "AMOUNT");
        if (q.vat() != null && q.vat().signum() < 0) throw bad("VAT cannot be negative.", "VAT");
        jdbc.update("UPDATE maintenance_jobs SET status = 'QUOTED', quote_excl = ?, quote_vat = ?, quoted_at = now(), note = COALESCE(?, note) WHERE id = ?",
                q.amountExcl(), q.vat() == null ? BigDecimal.ZERO : q.vat(), blank(q.note()), jobId);
        return jobs(t, requestId);
    }

    /** Approves one quote and cancels the other open ones on the request. */
    @Transactional
    public List<Job> approve(TenantId t, UUID requestId, UUID jobId, boolean isApprover, UUID user) {
        Map<String, Object> j = job(t, requestId, jobId);
        if (!MaintenanceJobRules.canMove((String) j.get("status"), "APPROVED")) throw bad("Only a quoted job can be approved.", "JOB_STATE");
        BigDecimal total = ((BigDecimal) j.get("quote_excl")).add((BigDecimal) j.get("quote_vat"));
        BigDecimal limit = ownerLimit(t, requestId);
        String problem = MaintenanceJobRules.approvalProblem(total, limit, isApprover, null, null);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "JOB_APPROVAL");
        // above the limit the person who appointed the contractor may not approve, unless nobody else can (the platform's sole-operator rule)
        if (!MaintenanceJobRules.withinLimit(total, limit))
            separation.require(t, "PROPERTY_APPROVE", (UUID) j.get("appointed_by"), user, "You cannot approve a quote for a contractor you appointed", "PROPERTY_JOB", jobId, "Maintenance quote");
        jdbc.update("UPDATE maintenance_jobs SET status = 'APPROVED', approved_by = ?, approved_at = now() WHERE id = ?", user, jobId);
        jdbc.update("UPDATE maintenance_jobs SET status = 'CANCELLED' WHERE request_id = ? AND id <> ? AND status IN ('QUOTING','QUOTED')", requestId, jobId);
        jdbc.update("UPDATE maintenance_requests SET status = CASE WHEN status = 'OPEN' THEN 'IN_PROGRESS' ELSE status END, updated_at = now() WHERE id = ? AND tenant_id = ?", requestId, t.getValue());
        return jobs(t, requestId);
    }

    @Transactional
    public List<Job> cancel(TenantId t, UUID requestId, UUID jobId) {
        Map<String, Object> j = job(t, requestId, jobId);
        if (!MaintenanceJobRules.canMove((String) j.get("status"), "CANCELLED")) throw bad("This job can no longer be cancelled.", "JOB_STATE");
        jdbc.update("UPDATE maintenance_jobs SET status = 'CANCELLED' WHERE id = ?", jobId);
        return jobs(t, requestId);
    }

    /** Records the contractor's final bill. A bill well over the approved quote needs an approver to accept it. */
    @Transactional
    public List<Job> complete(TenantId t, UUID requestId, UUID jobId, CompleteRequest c, boolean isApprover, UUID user) {
        Map<String, Object> j = job(t, requestId, jobId);
        if (!MaintenanceJobRules.canMove((String) j.get("status"), "COMPLETED")) throw bad("Only an approved job can be completed.", "JOB_STATE");
        if (c.amountExcl() == null || c.amountExcl().signum() <= 0) throw bad("Enter the final amount.", "AMOUNT");
        BigDecimal vat = c.vat() == null ? BigDecimal.ZERO : c.vat();
        if (vat.signum() < 0) throw bad("VAT cannot be negative.", "VAT");
        BigDecimal approved = ((BigDecimal) j.get("quote_excl")).add((BigDecimal) j.get("quote_vat"));
        UUID overrun = null;
        if (MaintenanceJobRules.overrunNeedsApproval(approved, c.amountExcl().add(vat))) {
            if (!isApprover) throw new HandyFlowException("The bill is more than the approved quote by too much. An approver must accept it.", HttpStatus.FORBIDDEN, "JOB_OVERRUN");
            overrun = user;
        }
        jdbc.update("UPDATE maintenance_jobs SET status = 'COMPLETED', final_excl = ?, final_vat = ?, invoice_ref = ?, completed_at = now(), overrun_ok_by = ? WHERE id = ?",
                c.amountExcl(), vat, blank(c.invoiceRef()), overrun, jobId);
        jdbc.update("UPDATE maintenance_requests SET status = 'DONE', resolved_at = COALESCE(resolved_at, now()), updated_at = now() WHERE id = ? AND tenant_id = ? AND status IN ('OPEN','IN_PROGRESS')", requestId, t.getValue());
        return jobs(t, requestId);
    }

    /** Charges the cost to the owner (it lands on the next owner statement as a cost) or to the tenant (a charge on the lease). Once only. */
    @Transactional
    public List<Job> recharge(TenantId t, UUID requestId, UUID jobId, String to, UUID user) {
        Map<String, Object> j = job(t, requestId, jobId);
        Map<String, Object> ctx = jdbc.queryForMap("""
                SELECT m.lease_id, m.title, p.id AS property_id, p.owner_id FROM maintenance_requests m JOIN leases l ON l.id = m.lease_id
                  JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id WHERE m.id = ? AND m.tenant_id = ?""", requestId, t.getValue());
        String target = to == null ? "" : to.toUpperCase();
        String problem = MaintenanceJobRules.rechargeProblem(target, ctx.get("owner_id") != null, j.get("recharged_at") != null, (String) j.get("status"));
        if (problem != null) throw bad(problem, "RECHARGE");
        // claim the job first, so two clicks cannot charge twice
        int claimed = jdbc.update("UPDATE maintenance_jobs SET recharge_to = ?, recharged_at = now() WHERE id = ? AND recharged_at IS NULL", target, jobId);
        if (claimed == 0) throw bad("This job has already been recharged.", "RECHARGE");
        BigDecimal excl = (BigDecimal) j.get("final_excl"), vat = (BigDecimal) j.get("final_vat");
        String what = "Repair: " + ctx.get("title") + " (" + jdbc.queryForObject("SELECT name FROM property_contractors WHERE id = ?", String.class, j.get("contractor_id")) + ")";
        String ref;
        if ("OWNER".equals(target)) {
            UUID id = owners.addExpense(t, new PropertyOwnerService.ExpenseRequest((UUID) ctx.get("owner_id"), (UUID) ctx.get("property_id"), LocalDate.now(), what,
                    jdbc.queryForObject("SELECT name FROM property_contractors WHERE id = ?", String.class, j.get("contractor_id")), (String) j.get("invoice_ref"), excl, vat), user);
            ref = "expense " + id;
        } else {
            // the tenant is charged the amount before VAT; the lease's own VAT treatment then applies
            UUID tx = ledger.postCharge(t, ledger.lease(t, (UUID) ctx.get("lease_id")), "OTHER", what, null, null, LocalDate.now(), excl, null, null, user, null);
            ref = "charge " + tx;
        }
        jdbc.update("UPDATE maintenance_jobs SET recharge_ref = ? WHERE id = ?", ref, jobId);
        return jobs(t, requestId);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private void request(TenantId t, UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM maintenance_requests WHERE id = ? AND tenant_id = ?", Integer.class, id, t.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException("Maintenance request", id.toString());
    }

    private Map<String, Object> job(TenantId t, UUID requestId, UUID jobId) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM maintenance_jobs WHERE id = ? AND request_id = ? AND tenant_id = ? FOR UPDATE", jobId, requestId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Job", jobId.toString());
        return r.get(0);
    }

    /** The owner's spending limit for the property of this request. Null when none is set or the property has no owner. */
    private BigDecimal ownerLimit(TenantId t, UUID requestId) {
        List<BigDecimal> r = jdbc.query("""
                SELECT o.spend_limit FROM maintenance_requests m JOIN leases l ON l.id = m.lease_id JOIN property_units u ON u.id = l.unit_id
                  JOIN properties p ON p.id = u.property_id JOIN property_owners o ON o.id = p.owner_id WHERE m.id = ? AND m.tenant_id = ?""",
                (rs, i) -> rs.getBigDecimal(1), requestId, t.getValue());
        return r.isEmpty() ? null : r.get(0);
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
