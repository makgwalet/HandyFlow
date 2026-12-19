package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Quote requests: a request for cover for a client, the quotes insurers return (typed by staff, no insurer integration, no system price), and
 * saved comparisons. The steps are fixed and only go forward: requested, submitted, received, presented, then accepted, declined or expired.
 * Quotes can be added or edited only while the request is submitted or received; presenting saves a frozen copy of the quotes, so what the client
 * was shown can be shown again. The service never grades or picks a quote for anyone. Accepting a quote creates one policy in the QUOTE state through the
 * policy service (nothing is bound, activated, invoiced or posted) and links it. Adviser and branch access apply through the client. The history
 * keeps the step reached, never an amount, a note or a name.
 */
@Service
@RequiredArgsConstructor
public class InsBrokQuoteService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;
    private final InsBrokPolicyService policyService;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT r.id, r.client_id AS \"clientId\", c.client_name AS \"clientName\", r.line_of_business AS \"lineOfBusiness\", r.description, r.status, "
                + "r.accepted_quote_id AS \"acceptedQuoteId\", r.policy_id AS \"policyId\", r.outcome_note AS \"outcomeNote\", r.created_at AS \"createdAt\", "
                + "(SELECT count(*) FROM insbrok_quotes q WHERE q.tenant_id = r.tenant_id AND q.request_id = r.id) AS \"quoteCount\" "
                + "FROM insbrok_quote_requests r JOIN insbrok_clients c ON c.id = r.client_id AND c.tenant_id = r.tenant_id WHERE r.tenant_id = ? ";
        if (status != null && !status.isBlank()) { sql += "AND r.status = ? "; args.add(status); }
        sql += access.clientScope(tenantId, "c", args);
        return jdbc.queryForList(sql + "ORDER BY r.created_at DESC LIMIT 500", args.toArray());
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID clientId, String line, String description, UUID userId) {
        InsBrokRules.requireQuoteRequest(line, description);
        access.requireClient(tenantId, clientId);
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_clients WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), clientId);
        if (n == null || n == 0) throw new IllegalArgumentException("Choose one of your clients");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_quote_requests (id, tenant_id, client_id, line_of_business, description, created_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, line, description.trim(), userId);
        history.record(tenantId, "CLIENT", clientId, "QUOTE_REQUESTED", "Quote requested");
        return id;
    }

    /** Quotes on a request, with the insurer's name. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> quotes(TenantId tenantId, UUID requestId) {
        requireRequest(tenantId, requestId);
        return jdbc.queryForList("SELECT q.id, q.insurer_id AS \"insurerId\", i.name AS \"insurerName\", q.product_name AS \"productName\", q.premium, q.frequency, q.excess, "
                + "q.sum_insured AS \"sumInsured\", q.received_on AS \"receivedOn\", q.valid_until AS \"validUntil\", q.limits, q.exclusions, q.conditions, q.benefits, q.adviser_note AS \"adviserNote\" "
                + "FROM insbrok_quotes q JOIN insbrok_insurers i ON i.id = q.insurer_id AND i.tenant_id = q.tenant_id WHERE q.tenant_id = ? AND q.request_id = ? ORDER BY q.created_at",
                tenantId.getValue(), requestId);
    }

    @Transactional
    public UUID addQuote(TenantId tenantId, UUID requestId, UUID insurerId, UUID productId, BigDecimal premium, String frequency, BigDecimal excess, BigDecimal sumInsured,
                         LocalDate receivedOn, LocalDate validUntil, String limits, String exclusions, String conditions, String benefits, String note, UUID userId) {
        Map<String, Object> r = requireRequest(tenantId, requestId);
        requireEditable(r);
        InsBrokRules.requireQuote(premium, frequency, excess, sumInsured, receivedOn, validUntil, limits, exclusions, conditions, benefits, note, LocalDate.now());
        String productName = requireInsurerAndProduct(tenantId, insurerId, productId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_quotes (id, tenant_id, request_id, insurer_id, product_id, product_name, premium, frequency, excess, sum_insured, received_on, valid_until, "
                + "limits, exclusions, conditions, benefits, adviser_note, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), requestId, insurerId, productId, productName, premium, frequency, excess, sumInsured, Date.valueOf(receivedOn),
                validUntil == null ? null : Date.valueOf(validUntil), blank(limits), blank(exclusions), blank(conditions), blank(benefits), blank(note), userId);
        history.record(tenantId, "CLIENT", (UUID) r.get("client_id"), "QUOTE_ADDED", "Quote added");
        return id;
    }

    /** Edits a quote while its request is still submitted or received. The insurer stays as it was. */
    @Transactional
    public void updateQuote(TenantId tenantId, UUID quoteId, UUID productId, BigDecimal premium, String frequency, BigDecimal excess, BigDecimal sumInsured,
                            LocalDate receivedOn, LocalDate validUntil, String limits, String exclusions, String conditions, String benefits, String note) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT request_id, insurer_id FROM insbrok_quotes WHERE tenant_id = ? AND id = ?", tenantId.getValue(), quoteId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokQuote", quoteId.toString());
        Map<String, Object> r = requireRequest(tenantId, (UUID) rows.get(0).get("request_id"));
        requireEditable(r);
        InsBrokRules.requireQuote(premium, frequency, excess, sumInsured, receivedOn, validUntil, limits, exclusions, conditions, benefits, note, LocalDate.now());
        // No product sent means the quote keeps the product it has; a product sent is checked against the insurer.
        String productName = requireInsurerAndProduct(tenantId, (UUID) rows.get(0).get("insurer_id"), productId);
        jdbc.update("UPDATE insbrok_quotes SET product_id = COALESCE(?, product_id), product_name = CASE WHEN ?::uuid IS NULL THEN product_name ELSE ? END, premium = ?, frequency = ?, excess = ?, sum_insured = ?, received_on = ?, valid_until = ?, "
                + "limits = ?, exclusions = ?, conditions = ?, benefits = ?, adviser_note = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                productId, productId, productName, premium, frequency, excess, sumInsured, Date.valueOf(receivedOn), validUntil == null ? null : Date.valueOf(validUntil),
                blank(limits), blank(exclusions), blank(conditions), blank(benefits), blank(note), tenantId.getValue(), quoteId);
        history.record(tenantId, "CLIENT", (UUID) r.get("client_id"), "QUOTE_EDITED", "Quote edited");
    }

    /** Saves a frozen copy of the quotes as they stand now, as the next version. */
    @Transactional
    public int saveComparison(TenantId tenantId, UUID requestId, UUID userId) {
        Map<String, Object> r = requireRequest(tenantId, requestId);
        if (!"RECEIVED".equals(String.valueOf(r.get("status")))) throw new IllegalStateException("Quotes can be compared once they are received and before they are presented");
        return snapshot(tenantId, requestId, false, userId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> comparisons(TenantId tenantId, UUID requestId) {
        requireRequest(tenantId, requestId);
        return jdbc.queryForList("SELECT version, presented, created_at AS \"createdAt\", snapshot::text AS snapshot FROM insbrok_quote_comparisons WHERE tenant_id = ? AND request_id = ? ORDER BY version DESC",
                tenantId.getValue(), requestId);
    }

    @Transactional
    public void move(TenantId tenantId, UUID requestId, String status, UUID quoteId, String note, UUID userId) {
        Map<String, Object> r = requireRequest(tenantId, requestId);
        String from = String.valueOf(r.get("status"));
        Integer count = jdbc.queryForObject("SELECT count(*) FROM insbrok_quotes WHERE tenant_id = ? AND request_id = ?", Integer.class, tenantId.getValue(), requestId);
        InsBrokRules.requireQuoteMove(from, status, count == null ? 0 : count, note);
        UUID policyId = null;
        if ("PRESENTED".equals(status)) {
            snapshot(tenantId, requestId, true, userId);
        } else if ("ACCEPTED".equals(status)) {
            policyId = accept(tenantId, r, requestId, quoteId);
        }
        int n = jdbc.update("UPDATE insbrok_quote_requests SET status = ?, accepted_quote_id = ?, policy_id = ?, outcome_note = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, "ACCEPTED".equals(status) ? quoteId : null, policyId, "DECLINED".equals(status) ? note.trim() : null, tenantId.getValue(), requestId, from);
        if (n == 0) throw new IllegalStateException("That quote request has just changed. Please reload it.");
        history.record(tenantId, "CLIENT", (UUID) r.get("client_id"), "QUOTE_" + status, "Quote request " + status.toLowerCase());
    }

    /** Creates the one QUOTE-state policy for the accepted quote. Nothing is bound, activated, invoiced or posted. */
    private UUID accept(TenantId tenantId, Map<String, Object> r, UUID requestId, UUID quoteId) {
        if (quoteId == null) throw new IllegalArgumentException("Choose the quote the client accepted");
        List<Map<String, Object>> q = jdbc.queryForList("SELECT insurer_id, premium, frequency, excess, sum_insured, valid_until FROM insbrok_quotes WHERE tenant_id = ? AND id = ? AND request_id = ?",
                tenantId.getValue(), quoteId, requestId);
        if (q.isEmpty()) throw new IllegalArgumentException("Choose a quote from this request");
        Date valid = (Date) q.get(0).get("valid_until");
        if (!InsBrokRules.quoteStillValid(valid == null ? null : valid.toLocalDate(), LocalDate.now())) throw new IllegalStateException("That quote has expired");
        return policyService.createQuote(tenantId, (UUID) r.get("client_id"), (UUID) q.get(0).get("insurer_id"), null, String.valueOf(r.get("line_of_business")), null, null,
                (BigDecimal) q.get(0).get("sum_insured"), (BigDecimal) q.get(0).get("premium"), String.valueOf(q.get(0).get("frequency")), (BigDecimal) q.get(0).get("excess"),
                null, null, null, "Created from an accepted quote").getId();
    }

    private int snapshot(TenantId tenantId, UUID requestId, boolean presented, UUID userId) {
        Integer v = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM insbrok_quote_comparisons WHERE tenant_id = ? AND request_id = ?", Integer.class, tenantId.getValue(), requestId);
        int version = v == null ? 1 : v;
        jdbc.update("INSERT INTO insbrok_quote_comparisons (id, tenant_id, request_id, version, snapshot, presented, created_by) "
                + "SELECT ?, ?, ?, ?, COALESCE(jsonb_agg(jsonb_build_object('insurer', i.name, 'product', q.product_name, 'premium', q.premium, 'frequency', q.frequency, 'excess', q.excess, "
                + "'sumInsured', q.sum_insured, 'receivedOn', to_char(q.received_on, 'YYYY-MM-DD'), 'validUntil', to_char(q.valid_until, 'YYYY-MM-DD'), 'limits', q.limits, "
                + "'exclusions', q.exclusions, 'conditions', q.conditions, 'benefits', q.benefits, 'adviserNote', q.adviser_note) ORDER BY q.created_at), '[]'::jsonb), ?, ? "
                + "FROM insbrok_quotes q JOIN insbrok_insurers i ON i.id = q.insurer_id AND i.tenant_id = q.tenant_id WHERE q.tenant_id = ? AND q.request_id = ?",
                UUID.randomUUID(), tenantId.getValue(), requestId, version, presented, userId, tenantId.getValue(), requestId);
        return version;
    }

    private Map<String, Object> requireRequest(TenantId tenantId, UUID requestId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status, line_of_business FROM insbrok_quote_requests WHERE tenant_id = ? AND id = ?", tenantId.getValue(), requestId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokQuoteRequest", requestId.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        return rows.get(0);
    }

    private void requireEditable(Map<String, Object> request) {
        if (!InsBrokRules.quotesEditable(String.valueOf(request.get("status")))) throw new IllegalStateException("Quotes can be added or changed only while the request is submitted or received");
    }

    /** Checks the insurer is the company's and, when a product is named, that it belongs to that insurer and is switched on. Returns the product's name. */
    private String requireInsurerAndProduct(TenantId tenantId, UUID insurerId, UUID productId) {
        Integer n = insurerId == null ? 0 : jdbc.queryForObject("SELECT count(*) FROM insbrok_insurers WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), insurerId);
        if (n == null || n == 0) throw new IllegalArgumentException("Choose one of your insurers");
        if (productId == null) return null;
        List<String> names = jdbc.queryForList("SELECT name FROM insbrok_products WHERE tenant_id = ? AND id = ? AND insurer_id = ? AND active", String.class, tenantId.getValue(), productId, insurerId);
        if (names.isEmpty()) throw new IllegalArgumentException("Choose a product that insurer offers");
        return names.get(0);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
