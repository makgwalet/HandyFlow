package za.co.handyflow.platform.payments.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.payments.PaymentProvider;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The payment rows, saved cards and the review list. Every write is made inside the caller's transaction. */
@Slf4j
@Component
@RequiredArgsConstructor
class PaymentStore {

    record Row(UUID id, UUID tenantId, String ownerKind, UUID ownerId, String kind, boolean automatic, boolean live, String reference, BigDecimal amount, String currency, String status,
               boolean allocated, BigDecimal received, BigDecimal refunded, String failure, String actionUrl, UUID methodId, boolean saveMethod, String payerEmail, UUID requestedBy, Instant createdAt) {
        boolean charge() { return "CHARGE".equals(kind); }

        /** Sent with the payment and compared when the provider answers: this is what ties the money to one company and one invoice. */
        Map<String, String> metadata() {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("payment", id.toString());
            m.put("company", tenantId.toString());
            m.put("for", ownerId == null ? ownerKind : ownerKind + ":" + ownerId);
            return m;
        }
    }

    record Card(UUID id, String token, String email, String brand, String last4, Instant savedAt) {
        @Override public String toString() { return "Card[hidden]"; }
    }

    private static final String COLUMNS = "SELECT * FROM payment_transactions ";

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;
    private final PlatformStaffFacade staff;
    private final Clock clock;

    void insert(Row p, String provider) {
        jdbc.update("""
            INSERT INTO payment_transactions (id, tenant_id, owner_kind, owner_id, kind, automatic, provider, live, reference, amount, currency, status, method_id, save_method, payer_email, requested_by, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'CREATED', ?, ?, ?, ?, ?)
            """, p.id(), p.tenantId(), p.ownerKind(), p.ownerId(), p.kind(), p.automatic(), provider, p.live(), p.reference(), p.amount(), p.currency(), p.methodId(), p.saveMethod(), p.payerEmail(), p.requestedBy(),
                Timestamp.from(p.createdAt()));
    }

    Row lock(UUID id) { return one(COLUMNS + "WHERE id = ? FOR UPDATE", id); }

    Row byReference(String reference) {
        List<Row> r = jdbc.query(COLUMNS + "WHERE reference = ?", (rs, i) -> row(rs), reference);
        return r.isEmpty() ? null : r.get(0);
    }

    Row one(String sql, Object... args) {
        List<Row> r = jdbc.query(sql, (rs, i) -> row(rs), args);
        if (r.isEmpty()) throw notFound();
        return r.get(0);
    }

    List<Row> charges(String ownerKind, UUID ownerId) {
        return jdbc.query(COLUMNS + "WHERE owner_kind = ? AND owner_id = ? AND kind = 'CHARGE' ORDER BY created_at, id", (rs, i) -> row(rs), ownerKind, ownerId);
    }

    List<Row> stillOpen(Instant createdBefore, Instant checkedBefore) {
        return jdbc.query(COLUMNS + "WHERE status IN ('CREATED', 'PENDING', 'UNKNOWN') AND created_at < ? AND (checked_at IS NULL OR checked_at < ?) ORDER BY created_at LIMIT 200",
                (rs, i) -> row(rs), Timestamp.from(createdBefore), Timestamp.from(checkedBefore));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("owner_kind"), rs.getObject("owner_id", UUID.class), rs.getString("kind"), rs.getBoolean("automatic"),
                rs.getBoolean("live"), rs.getString("reference"), rs.getBigDecimal("amount"), rs.getString("currency"), rs.getString("status"), rs.getBoolean("allocated"), rs.getBigDecimal("received_amount"),
                rs.getBigDecimal("refunded_amount"), rs.getString("failure"), rs.getString("action_url"), rs.getObject("method_id", UUID.class), rs.getBoolean("save_method"), rs.getString("payer_email"),
                rs.getObject("requested_by", UUID.class), rs.getTimestamp("created_at").toInstant());
    }

    // ── Saved cards ──────────────────────────────────────────────────────────────

    Card card(UUID tenant, String provider, boolean live) {
        List<Card> c = jdbc.query("SELECT id, token_enc, payer_email, brand, last4, created_at FROM payment_methods WHERE tenant_id = ? AND provider = ? AND live = ? AND status = 'ACTIVE'",
                (rs, i) -> new Card(rs.getObject(1, UUID.class), encryption.decrypt(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), tenant, provider, live);
        return c.isEmpty() ? null : c.get(0);
    }

    /** The newest card replaces the one before. */
    void saveCard(Row p, PaymentProvider.Card c, String provider) {
        Timestamp now = now();
        jdbc.update("UPDATE payment_methods SET status = 'REMOVED', removed_by = ?, removed_at = ? WHERE tenant_id = ? AND status = 'ACTIVE'", p.requestedBy(), now, p.tenantId());
        jdbc.update("INSERT INTO payment_methods (id, tenant_id, provider, live, token_enc, fingerprint, payer_email, brand, last4, consent_by, consent_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), p.tenantId(), provider, p.live(), encryption.encrypt(c.token()), sha256(c.fingerprint()), p.payerEmail(), c.brand() == null ? null : c.brand().strip().toLowerCase(java.util.Locale.ROOT), c.last4(),
                p.requestedBy(), Timestamp.from(p.createdAt()), now);
    }

    // ── What a person must look at ───────────────────────────────────────────────

    void review(String reason, String detail, UUID event, UUID payment, UUID tenant) {
        String d = detail.length() > 500 ? detail.substring(0, 500) : detail;
        jdbc.update("INSERT INTO payment_reviews (id, reason, detail, event_id, payment_id, tenant_id, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), reason, d, event, payment, tenant, now());
        log.warn("[PAYMENTS] For review: {} payment={} event={}", reason, payment, event);
        staff.tell("PAYMENT_REVIEW", "A payment needs someone to look at it", d, tenant);
    }

    Timestamp now() { return Timestamp.from(clock.instant()); }

    static HandyFlowException notFound() { return new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
