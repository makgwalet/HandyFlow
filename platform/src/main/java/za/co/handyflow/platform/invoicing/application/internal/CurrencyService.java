package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Which currency a quote or invoice is in, the rate it used, and the rates last used. */
@Service
@RequiredArgsConstructor
public class CurrencyService {

    private final JdbcTemplate jdbc;

    public record LineView(UUID id, BigDecimal foreignUnitPrice, BigDecimal foreignLineTotal) {}

    public record View(String currency, BigDecimal rate, BigDecimal foreignSubtotal, BigDecimal foreignVat, BigDecimal foreignTotal, List<LineView> lines) {}

    /** The currency and rate on a draft being written; rand documents carry neither. */
    @Transactional
    public void stamp(String table, UUID documentId, TenantId tenantId, String currency, BigDecimal rate) {
        boolean base = CurrencyRules.isBase(currency);
        jdbc.update("UPDATE " + safe(table) + " SET foreign_currency = ?, exchange_rate = ? WHERE id = ? AND tenant_id = ?",
                base ? null : CurrencyRules.clean(currency), base ? null : rate, documentId, tenantId.getValue());
        if (!base) rememberRate(tenantId, CurrencyRules.clean(currency), rate);
    }

    @Transactional
    public void rememberRate(TenantId tenantId, String currency, BigDecimal rate) {
        int n = jdbc.update("UPDATE inv_currency_rate SET rate = ?, updated_at = now() WHERE tenant_id = ? AND currency = ?", rate, tenantId.getValue(), currency);
        if (n == 0) jdbc.update("INSERT INTO inv_currency_rate (tenant_id, currency, rate) VALUES (?,?,?)", tenantId.getValue(), currency, rate);
    }

    @Transactional(readOnly = true)
    public Map<String, BigDecimal> lastRates(TenantId tenantId) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        jdbc.query("SELECT currency, rate FROM inv_currency_rate WHERE tenant_id = ? ORDER BY currency",
                rs -> { out.put(rs.getString("currency"), rs.getBigDecimal("rate")); }, tenantId.getValue());
        return out;
    }

    /** The currency of a document, or null for rand. */
    @Transactional(readOnly = true)
    public String currencyOf(String table, UUID documentId, TenantId tenantId) {
        var rows = jdbc.queryForList("SELECT foreign_currency FROM " + safe(table) + " WHERE id = ? AND tenant_id = ?", String.class, documentId, tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional(readOnly = true)
    public BigDecimal rateOf(String table, UUID documentId, TenantId tenantId) {
        var rows = jdbc.queryForList("SELECT exchange_rate FROM " + safe(table) + " WHERE id = ? AND tenant_id = ?", BigDecimal.class, documentId, tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The foreign prices and totals of a document; null for a rand document. */
    @Transactional(readOnly = true)
    public View view(String kind, UUID documentId, TenantId tenantId) {
        String table = "invoices".equals(kind) ? "invoices" : "quotes";
        String lines = "invoices".equals(kind) ? "invoice_line_items" : "quote_line_items";
        String fk = "invoices".equals(kind) ? "invoice_id" : "quote_id";
        var head = jdbc.queryForList("SELECT foreign_currency, exchange_rate FROM " + table + " WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", documentId, tenantId.getValue());
        if (head.isEmpty()) throw new ResourceNotFoundException("invoices".equals(kind) ? "Invoice" : "Quote", documentId.toString());
        String code = (String) head.get(0).get("foreign_currency");
        BigDecimal rate = (BigDecimal) head.get(0).get("exchange_rate");
        if (code == null || rate == null) return null;
        List<LineView> out = new ArrayList<>();
        BigDecimal sub = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (var r : jdbc.queryForList("SELECT id, quantity, unit_price, foreign_unit_price, discount_percent, vat_rate FROM " + lines
                + " WHERE " + fk + " = ? AND tenant_id = ? ORDER BY sort_order", documentId, tenantId.getValue())) {
            BigDecimal fp = r.get("foreign_unit_price") != null ? (BigDecimal) r.get("foreign_unit_price") : CurrencyRules.fromBase((BigDecimal) r.get("unit_price"), rate);
            BigDecimal line = CurrencyRules.foreignLine((BigDecimal) r.get("quantity"), fp, (BigDecimal) r.get("discount_percent"));
            sub = sub.add(line);
            vat = vat.add(CurrencyRules.foreignVat(line, (BigDecimal) r.get("vat_rate")));
            out.add(new LineView((UUID) r.get("id"), fp, line));
        }
        return new View(code, rate, sub, vat, sub.add(vat), out);
    }

    private static String safe(String table) {
        if (!"invoices".equals(table) && !"quotes".equals(table)) throw new IllegalArgumentException("Unknown table");
        return table;
    }
}
