package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.internal.PropertyMaintenanceJobService.QuoteRequest;
import za.co.handyflow.platform.property.domain.model.ContractorPortalRules;
import za.co.handyflow.platform.property.domain.model.LeaseSigningRules;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The contractor's private job link: see the job, send a quote, decline, or claim completion (PR-30). Staff still approve quotes and confirm completion. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContractorPortalService {

    public record View(String contractor, String property, String unit, String title, String description, boolean urgent, String status, BigDecimal quoteExcl, BigDecimal quoteVat,
                       BigDecimal claimExcl, BigDecimal claimVat, String claimInvoiceRef, OffsetDateTime claimedAt, boolean canQuote, boolean canDecline, boolean canClaim, String note) {}
    public record Claim(UUID jobId, BigDecimal amountExcl, BigDecimal vat, String invoiceRef, String note, OffsetDateTime claimedAt) {}
    public record ClaimRequest(BigDecimal amountExcl, BigDecimal vat, String invoiceRef, String note) {}

    private final JdbcTemplate jdbc;
    private final PropertyMaintenanceJobService jobs;
    private final EmailService email;

    @Value("${contracting.signing.base-url:http://localhost:5173}")
    private String baseUrl;

    // ── Staff side ──────────────────────────────────────────────────────────

    /** Makes a new link (the old one stops working) and emails it to the contractor. Only for jobs waiting for a quote or approved. */
    @Transactional
    public void invite(TenantId t, UUID requestId, UUID jobId) {
        List<Map<String, Object>> r = jdbc.queryForList("""
                SELECT j.status, c.name AS cname, c.email AS cemail, mr.title, (p.name || ' / ' || u.unit_number) AS place
                  FROM maintenance_jobs j JOIN property_contractors c ON c.id = j.contractor_id JOIN maintenance_requests mr ON mr.id = j.request_id
                  JOIN leases l ON l.id = mr.lease_id JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE j.id = ? AND j.request_id = ? AND j.tenant_id = ?""", jobId, requestId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Job", jobId.toString());
        Map<String, Object> j = r.get(0);
        String status = (String) j.get("status");
        if (!"QUOTING".equals(status) && !"QUOTED".equals(status) && !"APPROVED".equals(status)) throw new HandyFlowException("A link can only be sent for a job that is waiting for a quote or approved.", HttpStatus.CONFLICT, "JOB_STATE");
        String to = (String) j.get("cemail");
        if (to == null || to.isBlank()) throw new HandyFlowException("This contractor has no email address.", HttpStatus.BAD_REQUEST, "NO_EMAIL");
        String token = LeaseSigningRules.newToken();
        jdbc.update("UPDATE maintenance_jobs SET portal_token_hash = ?, portal_expires_at = ? WHERE id = ?", hash(token), Timestamp.from(Instant.now().plus(ContractorPortalRules.LINK_DAYS, ChronoUnit.DAYS)), jobId);
        event(t.getValue(), jobId, "INVITED", null);
        String ask = "APPROVED".equals(status) ? "The quote was approved. When the work is done, claim completion on the page with your invoice number." : "Please send us your quote on the page.";
        String body = "<p>Hello " + esc((String) j.get("cname")) + ",</p><p>Job: <b>" + esc((String) j.get("title")) + "</b> at " + esc((String) j.get("place")) + ".</p><p>" + ask + "</p>"
                + "<p><a href=\"" + baseUrl + "/job/" + token + "\">Open the job</a></p><p>The link works for " + ContractorPortalRules.LINK_DAYS + " days. If you did not expect this, ignore this email.</p>";
        try { email.send(to, "Job: " + j.get("title"), body); }
        catch (Exception e) { log.error("[Property] Contractor email failed job={}: {}", jobId, e.getMessage(), e); }
    }

    @Transactional(readOnly = true)
    public List<Claim> claims(TenantId t, UUID requestId) {
        return jdbc.query("SELECT id, claim_excl, claim_vat, claim_invoice_ref, claim_note, claimed_at FROM maintenance_jobs WHERE request_id = ? AND tenant_id = ? AND claimed_at IS NOT NULL",
                (rs, i) -> new Claim(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class)), requestId, t.getValue());
    }

    // ── Contractor side (no sign-in, the link is the key) ───────────────────

    @Transactional
    public View open(String token, String ip) {
        Row r = row(token);
        event(r.tenant, r.id, "OPENED", ip);
        return view(r.id);
    }

    @Transactional
    public View quote(String token, QuoteRequest q, String ip) {
        Row r = row(token);
        if (!ContractorPortalRules.canQuote(r.status)) throw new HandyFlowException("This job is not taking quotes.", HttpStatus.CONFLICT, "JOB_STATE");
        jobs.quote(TenantId.of(r.tenant), r.requestId, r.id, q);
        event(r.tenant, r.id, "QUOTED", ip);
        return view(r.id);
    }

    @Transactional
    public View decline(String token, String reason, String ip) {
        Row r = row(token);
        if (!ContractorPortalRules.canDecline(r.status)) throw new HandyFlowException("This job can no longer be declined.", HttpStatus.CONFLICT, "JOB_STATE");
        jdbc.update("UPDATE maintenance_jobs SET status = 'CANCELLED', decline_reason = ? WHERE id = ?", trim(reason, 300), r.id);
        event(r.tenant, r.id, "DECLINED", ip);
        return view(r.id);
    }

    /** Records what the contractor says they did and what they charge. Staff confirm completion on their side. */
    @Transactional
    public View claim(String token, ClaimRequest c, String ip) {
        Row r = row(token);
        if (!ContractorPortalRules.canClaim(r.status)) throw new HandyFlowException("Completion can only be claimed on an approved job.", HttpStatus.CONFLICT, "JOB_STATE");
        String problem = ContractorPortalRules.claimProblem(c.amountExcl(), c.vat(), c.invoiceRef());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CLAIM");
        jdbc.update("UPDATE maintenance_jobs SET claim_excl = ?, claim_vat = ?, claim_invoice_ref = ?, claim_note = ?, claimed_at = now() WHERE id = ?",
                c.amountExcl(), c.vat() == null ? BigDecimal.ZERO : c.vat(), c.invoiceRef().trim(), trim(c.note(), 500), r.id);
        event(r.tenant, r.id, "CLAIMED", ip);
        return view(r.id);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private record Row(UUID id, UUID tenant, UUID requestId, String status) {}

    private Row row(String token) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT id, tenant_id, request_id, status, portal_expires_at FROM maintenance_jobs WHERE portal_token_hash = ? FOR UPDATE", hash(token == null ? "" : token));
        if (r.isEmpty()) throw new HandyFlowException("This link is not valid.", HttpStatus.NOT_FOUND, "LINK");
        Map<String, Object> m = r.get(0);
        Timestamp exp = (Timestamp) m.get("portal_expires_at");
        String problem = ContractorPortalRules.linkProblem((String) m.get("status"), exp == null ? null : exp.toInstant(), Instant.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.GONE, "LINK");
        return new Row((UUID) m.get("id"), (UUID) m.get("tenant_id"), (UUID) m.get("request_id"), (String) m.get("status"));
    }

    private View view(UUID jobId) {
        return jdbc.queryForObject("""
                SELECT c.name, p.name, u.unit_number, mr.title, mr.description, mr.urgent, j.status, j.quote_excl, j.quote_vat, j.claim_excl, j.claim_vat, j.claim_invoice_ref, j.claimed_at, j.note
                  FROM maintenance_jobs j JOIN property_contractors c ON c.id = j.contractor_id JOIN maintenance_requests mr ON mr.id = j.request_id
                  JOIN leases l ON l.id = mr.lease_id JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id WHERE j.id = ?""",
                (rs, i) -> new View(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                        rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getString(12), rs.getObject(13, OffsetDateTime.class),
                        ContractorPortalRules.canQuote(rs.getString(7)), ContractorPortalRules.canDecline(rs.getString(7)), ContractorPortalRules.canClaim(rs.getString(7)), rs.getString(14)), jobId);
    }

    private void event(UUID tenant, UUID jobId, String action, String ip) {
        jdbc.update("INSERT INTO maintenance_job_portal_events (id, tenant_id, job_id, action, ip) VALUES (?,?,?,?,?)", UUID.randomUUID(), tenant, jobId, action, ip);
    }

    private static String hash(String token) { return LeaseSigningRules.sha256("contractor-job-token:" + token); }
    private static String trim(String s, int max) { if (s == null || s.isBlank()) return null; String x = s.trim(); return x.length() > max ? x.substring(0, max) : x; }
    private static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
}
