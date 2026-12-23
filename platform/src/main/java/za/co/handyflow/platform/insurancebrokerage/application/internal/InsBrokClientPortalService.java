package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokClientLinkRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a client sees through their private link: their own policies and their own commission invoices, read only. There is no sign-in: the link's secret is
 * the credential, so every request re-checks it, and a wrong, expired, switched-off or inactive-client link all look the same (not found). Everything is for
 * the one client the link was made for. It shows no commission rate, notes, cancellation reasons, bank details, contact details or identity numbers, and it can
 * change nothing. Deliberately NOT transactional here: the rate limiter and the use counter write.
 */
@Service
@RequiredArgsConstructor
public class InsBrokClientPortalService {

    public record Link(UUID id, UUID tenantId, UUID clientId, boolean showFees, Instant expiresAt) {}

    private final JdbcTemplate jdbc;
    private final RateLimiter rateLimiter;
    private final FeatureGuard featureGuard;
    private final InsBrokPolicyDocumentService documents;

    private static HandyFlowException notFound() { return new HandyFlowException("This link is not available", HttpStatus.NOT_FOUND, "NOT_FOUND"); }

    public Link resolve(String token, String clientIp) {
        String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp;
        if (!rateLimiter.tryConsume("brokerage:client:" + ip, 60, 60_000L)) throw new HandyFlowException("Too many requests, please try again shortly", HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED");
        if (!InsBrokClientLinkRules.tokenFormatOk(token)) throw notFound();
        record Row(UUID id, UUID tenant, UUID client, boolean fees, Instant expires, Instant revoked) {}
        Row r = jdbc.query("SELECT l.id, l.tenant_id, l.client_id, l.show_fees, l.expires_at, l.revoked_at FROM insbrok_client_links l "
                        + "JOIN insbrok_clients c ON c.id = l.client_id AND c.tenant_id = l.tenant_id AND c.active = true WHERE l.token_hash = ?",
                rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBoolean(4), rs.getTimestamp(5).toInstant(),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()) : null, InsBrokClientLinkRules.hash(token));
        if (r == null || !"ACTIVE".equals(InsBrokClientLinkRules.state(r.expires(), r.revoked(), Instant.now()))) throw notFound();
        jdbc.update("UPDATE insbrok_client_links SET last_used_at = now(), use_count = use_count + 1 WHERE tenant_id = ? AND id = ?", r.tenant(), r.id());
        return new Link(r.id(), r.tenant(), r.client(), r.fees(), r.expires());
    }

    private void requireModule(Link l) {
        TenantContext.setTenantId(l.tenantId().toString());
        try {
            featureGuard.requireModule("insurancebrokerage");
        } finally {
            TenantContext.clear();
        }
    }

    public Map<String, Object> overview(Link l) {
        requireModule(l);
        Object tenant = l.tenantId();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("clientName", jdbc.queryForObject("SELECT client_name FROM insbrok_clients WHERE tenant_id = ? AND id = ?", String.class, tenant, l.clientId()));
        out.put("expiresAt", l.expiresAt());

        List<Map<String, Object>> policies = new ArrayList<>();
        jdbc.query("SELECT p.id, p.policy_number, i.name AS insurer, p.line_of_business, p.asset_type, p.asset_reference, p.start_date, p.expiry_date, p.status, "
                        + "p.premium_amount, p.premium_frequency, p.sum_insured, p.excess_amount FROM insbrok_policies p "
                        + "LEFT JOIN insbrok_insurers i ON i.id = p.insurer_id AND i.tenant_id = p.tenant_id "
                        + "WHERE p.tenant_id = ? AND p.client_id = ? AND p.status <> 'QUOTE' ORDER BY p.expiry_date DESC NULLS LAST, p.created_at DESC LIMIT 200",
                rs -> {
                    String status = rs.getString("status");
                    if (!InsBrokClientLinkRules.policyVisible(status)) return;
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject("id", UUID.class));
                    m.put("policyNumber", rs.getString("policy_number"));
                    m.put("insurer", rs.getString("insurer"));
                    m.put("lineOfBusiness", rs.getString("line_of_business"));
                    m.put("assetType", rs.getString("asset_type"));
                    m.put("assetReference", rs.getString("asset_reference"));
                    m.put("startDate", rs.getObject("start_date", LocalDate.class));
                    m.put("expiryDate", rs.getObject("expiry_date", LocalDate.class));
                    m.put("status", status);
                    m.put("premiumAmount", rs.getBigDecimal("premium_amount"));
                    m.put("premiumFrequency", rs.getString("premium_frequency"));
                    m.put("sumInsured", rs.getBigDecimal("sum_insured"));
                    m.put("excessAmount", rs.getBigDecimal("excess_amount"));
                    policies.add(m);
                }, tenant, l.clientId());
        out.put("policies", policies);

        List<Map<String, Object>> invoices = new ArrayList<>();
        jdbc.query("SELECT v.id, v.invoice_number, v.invoice_date, v.due_date, v.total, v.amount_paid, v.credited_amount, v.status, p.policy_number "
                        + "FROM insbrok_commission_invoices v LEFT JOIN insbrok_policies p ON p.id = v.policy_id AND p.tenant_id = v.tenant_id "
                        + "WHERE v.tenant_id = ? AND v.client_id = ? AND v.status <> 'DRAFT' ORDER BY v.invoice_date DESC, v.created_at DESC LIMIT 200",
                rs -> {
                    String status = rs.getString("status");
                    if (!InsBrokClientLinkRules.invoiceVisible(status)) return;
                    BigDecimal total = rs.getBigDecimal("total"), paid = rs.getBigDecimal("amount_paid"), credited = rs.getBigDecimal("credited_amount");
                    BigDecimal balance = total.subtract(paid).subtract(credited).max(BigDecimal.ZERO);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject("id", UUID.class));
                    m.put("invoiceNumber", rs.getString("invoice_number"));
                    m.put("policyNumber", rs.getString("policy_number"));
                    m.put("invoiceDate", rs.getObject("invoice_date", LocalDate.class));
                    m.put("dueDate", rs.getObject("due_date", LocalDate.class));
                    m.put("total", total);
                    m.put("amountPaid", paid);
                    m.put("creditedAmount", credited);
                    m.put("balance", balance);
                    m.put("status", status);
                    invoices.add(m);
                }, tenant, l.clientId());
        out.put("invoices", invoices);

        if (l.showFees()) {
            List<Map<String, Object>> fees = new ArrayList<>();
            jdbc.query("SELECT id, fee_type_name, amount, charged_on, reference, status, paid_on FROM insbrok_client_fees WHERE tenant_id = ? AND client_id = ? ORDER BY charged_on DESC, created_at DESC LIMIT 200",
                    rs -> {
                        String ref = rs.getString("reference");
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("id", rs.getObject("id", UUID.class));
                        m.put("feeType", rs.getString("fee_type_name"));
                        m.put("amount", rs.getBigDecimal("amount"));
                        m.put("chargedOn", rs.getObject("charged_on", LocalDate.class));
                        m.put("reference", ref == null || InsBrokRules.looksLikeIdNumber(ref) ? null : ref);
                        m.put("status", rs.getString("status"));
                        m.put("paidOn", rs.getObject("paid_on", LocalDate.class));
                        fees.add(m);
                    }, tenant, l.clientId());
            out.put("fees", fees);
        }

        List<Map<String, Object>> docs = new ArrayList<>();
        jdbc.query("SELECT d.id, d.policy_id, d.doc_type, d.file_name, d.size_bytes, d.uploaded_at FROM insbrok_policy_documents d "
                        + "JOIN insbrok_policies p ON p.id = d.policy_id AND p.tenant_id = d.tenant_id "
                        + "WHERE d.tenant_id = ? AND p.client_id = ? AND d.shared_with_client = true AND p.status <> 'QUOTE' ORDER BY d.uploaded_at DESC LIMIT 200",
                rs -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getObject("id", UUID.class));
                    m.put("policyId", rs.getObject("policy_id", UUID.class));
                    m.put("docType", rs.getString("doc_type"));
                    m.put("fileName", rs.getString("file_name"));
                    m.put("sizeBytes", rs.getLong("size_bytes"));
                    docs.add(m);
                }, tenant, l.clientId());
        out.put("documents", docs);
        return out;
    }

    /** A file the client may download: only one staff shared, of this client's own policy. A file of a quote is not reachable. */
    public InsBrokPolicyDocumentService.Download download(Link l, UUID docId) {
        requireModule(l);
        return documents.downloadShared(l.tenantId(), l.clientId(), docId);
    }
}
