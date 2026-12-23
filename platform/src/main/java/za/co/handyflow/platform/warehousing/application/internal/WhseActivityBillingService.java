package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Activity billing (rate cards), part 1: a client's price list per event, the per-client switch, manual charges and the list of
 * charges. Nothing here puts anything on an invoice; the switch is off for every client. Prices are never edited (a new price is a
 * new row, starting today or later), accruals never change once written, and every change is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseActivityBillingService {

    /** Most charges one list call returns. */
    public static final int LIST_LIMIT = 500;

    private final JdbcTemplate jdbc;

    /** Same billing zone the accrual job cuts days in. */
    @org.springframework.beans.factory.annotation.Value("${handyflow.warehousing.billing-zone:Africa/Johannesburg}")
    private String billingZone = "Africa/Johannesburg";

    public record RateRow(UUID id, String eventType, BigDecimal unitPrice, LocalDate effectiveFrom, String note, Instant createdAt) {}
    public record ChargeRow(UUID id, String eventType, LocalDate eventDate, String sourceType, UUID sourceId, BigDecimal quantity,
                            BigDecimal unitPrice, BigDecimal amount, String description, UUID invoiceId) {}
    public record Overview(boolean enabled, List<RateRow> rates) {}

    private LocalDate today() { return LocalDate.now(java.time.ZoneId.of(billingZone)); }

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, UUID clientId) {
        boolean enabled = requireClient(tenantId, clientId);
        List<RateRow> rates = jdbc.query("""
                SELECT id, event_type, unit_price, effective_from, note, created_at FROM whse_activity_rates
                 WHERE tenant_id = ? AND client_id = ? ORDER BY event_type, effective_from DESC""",
                (rs, i) -> new RateRow(rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getBigDecimal("unit_price"),
                        rs.getDate("effective_from").toLocalDate(), rs.getString("note"), rs.getTimestamp("created_at").toInstant()),
                tenantId.getValue(), clientId);
        return new Overview(enabled, rates);
    }

    @Transactional
    public UUID addRate(TenantId tenantId, UUID clientId, String eventType, BigDecimal unitPrice, LocalDate effectiveFrom, String note, UUID actor) {
        requireActor(actor);
        WhseActivityRules.checkRate(eventType, unitPrice, effectiveFrom, note, today());
        requireClient(tenantId, clientId);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO whse_activity_rates (id, tenant_id, client_id, event_type, unit_price, effective_from, note, created_by) VALUES (?,?,?,?,?,?,?,?)",
                    id, tenantId.getValue(), clientId, eventType, unitPrice, effectiveFrom, trim(note), actor);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("This client already has a price for " + eventType + " starting " + effectiveFrom + ". Prices are not edited; choose a later start.",
                    HttpStatus.CONFLICT, "ACTIVITY_RATE_EXISTS");
        }
        audit(tenantId, actor, "WHSE_ACTIVITY_RATE_ADDED", "WHSE_ACTIVITY_RATE", id,
                "{\"clientId\":\"" + clientId + "\",\"eventType\":\"" + eventType + "\",\"unitPrice\":" + unitPrice.toPlainString() + ",\"effectiveFrom\":\"" + effectiveFrom + "\"}");
        return id;
    }

    @Transactional
    public void setSwitch(TenantId tenantId, UUID clientId, boolean enabled, String reason, UUID actor) {
        requireActor(actor);
        WhseActivityRules.checkReason(reason);
        boolean was = requireClient(tenantId, clientId);
        if (was == enabled) return;
        jdbc.update("UPDATE whse_clients SET activity_billing = ? WHERE id = ? AND tenant_id = ?", enabled, clientId, tenantId.getValue());
        audit(tenantId, actor, enabled ? "WHSE_ACTIVITY_BILLING_ON" : "WHSE_ACTIVITY_BILLING_OFF", "WHSE_CLIENT", clientId,
                "{\"enabled\":" + enabled + ",\"reason\":" + jsonText(reason.trim()) + "}");
    }

    /** A named service charged by hand (labelling, kitting, special handling). Only while the client's switch is on, or it would never be billed. */
    @Transactional
    public UUID addManualCharge(TenantId tenantId, UUID clientId, String description, BigDecimal quantity, BigDecimal unitPrice, LocalDate eventDate, UUID actor) {
        requireActor(actor);
        WhseActivityRules.checkManualCharge(description, quantity, unitPrice, eventDate, today());
        if (!requireClient(tenantId, clientId)) {
            throw new HandyFlowException("Activity billing is off for this client, so a charge would never reach an invoice. Switch it on first.",
                    HttpStatus.CONFLICT, "ACTIVITY_BILLING_OFF");
        }
        UUID id = UUID.randomUUID();
        BigDecimal amount = WhseActivityRules.amount(quantity, unitPrice);
        jdbc.update("""
                INSERT INTO whse_activity_accruals (id, tenant_id, client_id, event_type, event_date, source_type, source_id, quantity, unit_price, amount, description, created_by)
                VALUES (?,?,?,'MANUAL',?,'MANUAL',?,?,?,?,?,?)""",
                id, tenantId.getValue(), clientId, eventDate, id, quantity, unitPrice, amount, description.trim(), actor);
        audit(tenantId, actor, "WHSE_ACTIVITY_CHARGE_ADDED", "WHSE_ACTIVITY_CHARGE", id,
                "{\"clientId\":\"" + clientId + "\",\"quantity\":" + quantity.toPlainString() + ",\"unitPrice\":" + unitPrice.toPlainString() + ",\"amount\":" + amount.toPlainString() + ",\"eventDate\":\"" + eventDate + "\"}");
        return id;
    }

    /** {@code billed}: true = only billed, false = only unbilled, null = all. Newest first, at most {@link #LIST_LIMIT}. */
    @Transactional(readOnly = true)
    public List<ChargeRow> charges(TenantId tenantId, UUID clientId, Boolean billed) {
        requireClient(tenantId, clientId);
        String filter = billed == null ? "" : billed ? " AND billing_invoice_id IS NOT NULL" : " AND billing_invoice_id IS NULL";
        return jdbc.query("""
                SELECT id, event_type, event_date, source_type, source_id, quantity, unit_price, amount, description, billing_invoice_id
                  FROM whse_activity_accruals WHERE tenant_id = ? AND client_id = ?""" + filter + " ORDER BY event_date DESC, created_at DESC LIMIT " + LIST_LIMIT,
                (rs, i) -> new ChargeRow(rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getDate("event_date").toLocalDate(),
                        rs.getString("source_type"), rs.getObject("source_id", UUID.class), rs.getBigDecimal("quantity"), rs.getBigDecimal("unit_price"),
                        rs.getBigDecimal("amount"), rs.getString("description"), rs.getObject("billing_invoice_id", UUID.class)),
                tenantId.getValue(), clientId);
    }

    /** The charges that are on one invoice, oldest first. Empty for an invoice of another tenant or one with none. */
    @Transactional(readOnly = true)
    public List<ChargeRow> invoiceCharges(TenantId tenantId, UUID invoiceId) {
        return jdbc.query("""
                SELECT id, event_type, event_date, source_type, source_id, quantity, unit_price, amount, description, billing_invoice_id
                  FROM whse_activity_accruals WHERE tenant_id = ? AND billing_invoice_id = ? ORDER BY event_date, created_at""",
                (rs, i) -> new ChargeRow(rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getDate("event_date").toLocalDate(),
                        rs.getString("source_type"), rs.getObject("source_id", UUID.class), rs.getBigDecimal("quantity"), rs.getBigDecimal("unit_price"),
                        rs.getBigDecimal("amount"), rs.getString("description"), rs.getObject("billing_invoice_id", UUID.class)),
                tenantId.getValue(), invoiceId);
    }

    /** @return whether activity billing is on for the client; throws when the client is not this tenant's. */
    private boolean requireClient(TenantId tenantId, UUID clientId) {
        List<Boolean> on = jdbc.query("SELECT activity_billing FROM whse_clients WHERE id = ? AND tenant_id = ?",
                (rs, i) -> rs.getBoolean(1), clientId, tenantId.getValue());
        if (on.isEmpty()) throw new ResourceNotFoundException("Client", clientId.toString());
        return on.get(0);
    }

    private static void requireActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private void audit(TenantId tenantId, UUID actor, String action, String itemType, UUID itemId, String afterJson) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, ?, ?, ?::jsonb)",
                tenantId.getValue(), actor, name, action, itemType, itemId, afterJson);
        log.info("[Warehousing] {} tenant={} by={} id={}", action, tenantId.getValue(), actor, itemId);
    }

    private static String jsonText(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ") + "\"";
    }

    private static String trim(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
