package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.LeaseSigningRules;
import za.co.handyflow.platform.property.domain.model.TrustRules;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Owner mandates, the monthly trust reconciliation and the auditor's read-only pack (PR-31). */
@Service
@RequiredArgsConstructor
public class PropertyAgencyService {

    public record Mandate(UUID id, UUID ownerId, String owner, UUID propertyId, String property, String kind, LocalDate start, LocalDate end, int noticeDays, BigDecimal commissionPct, BigDecimal lettingFee,
                          String documentRef, String status, String state, LocalDate endedOn) {}
    public record MandateRequest(UUID ownerId, UUID propertyId, String kind, LocalDate start, LocalDate end, Integer noticeDays, BigDecimal commissionPct, BigDecimal lettingFee, String documentRef) {}
    public record RecItem(UUID id, String kind, BigDecimal amount, String description) {}
    public record RecItemRequest(String kind, BigDecimal amount, String description) {}
    public record OwnerLine(String owner, BigDecimal payoutsOwing, BigDecimal reservesHeld, BigDecimal thisMonthCollected, BigDecimal depositsHeld, BigDecimal required) {}
    public record Rec(UUID id, LocalDate asOf, BigDecimal bankBalance, BigDecimal itemsNet, BigDecimal adjustedBank, BigDecimal ownersLedger, BigDecimal depositsLedger, BigDecimal ledgerTotal, BigDecimal depositRegister,
                      BigDecimal bankDifference, BigDecimal depositDifference, String note, String status, boolean shortfall, List<RecItem> items, String detail, OffsetDateTime signedAt) {}
    public record RecRequest(LocalDate asOf, BigDecimal bankBalance, List<RecItemRequest> items, String note) {}
    public record AuditorLink(UUID id, String name, String email, LocalDate from, LocalDate to, OffsetDateTime expiresAt, boolean revoked, long views) {}
    public record AuditorLinkRequest(String name, String email, LocalDate from, LocalDate to) {}
    public record Pack(LocalDate from, LocalDate to, List<Mandate> mandates, List<Rec> reconciliations, List<Map<String, Object>> statements, List<Map<String, Object>> deposits, List<String> exceptions) {}

    private static final int LINK_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final PropertyOwnerService owners;
    private final DepositService deposits;
    private final SeparationOfDutiesChecker separation;
    private final PropertyScopeService scope;
    private final EmailService email;
    private final org.springframework.beans.factory.ObjectProvider<com.fasterxml.jackson.databind.ObjectMapper> mapper;

    @org.springframework.beans.factory.annotation.Value("${contracting.signing.base-url:http://localhost:5173}")
    private String baseUrl;

    // ── Mandates ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Mandate> mandates(TenantId t) {
        LocalDate today = LocalDate.now();
        return jdbc.query("""
                SELECT m.id, m.owner_id, o.name, m.property_id, p.name, m.kind, m.start_date, m.end_date, m.notice_days, m.commission_pct, m.letting_fee, m.document_ref, m.status, m.ended_on
                  FROM property_owner_mandates m JOIN property_owners o ON o.id = m.owner_id LEFT JOIN properties p ON p.id = m.property_id
                 WHERE m.tenant_id = ? ORDER BY o.name, m.start_date DESC""",
                (rs, i) -> {
                    LocalDate s = rs.getDate(7).toLocalDate(), e = rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate();
                    String status = rs.getString(13);
                    return new Mandate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), s, e, rs.getInt(9),
                            rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getString(12), status, "ENDED".equals(status) ? "ENDED" : TrustRules.mandateState(s, e, rs.getInt(9), today),
                            rs.getDate(14) == null ? null : rs.getDate(14).toLocalDate());
                }, t.getValue());
    }

    @Transactional
    public List<Mandate> addMandate(TenantId t, MandateRequest r, UUID user) {
        if (r.ownerId() == null || jdbc.queryForObject("SELECT count(*) FROM property_owners WHERE id = ? AND tenant_id = ?", Integer.class, r.ownerId(), t.getValue()) == 0) throw new ResourceNotFoundException("Owner", String.valueOf(r.ownerId()));
        String kind = r.kind() == null ? "" : r.kind().toUpperCase();
        if (!Set.of("FULL", "LETTING_ONLY", "COLLECTION").contains(kind)) throw bad("Choose full management, letting only or collection only.", "KIND");
        if (r.start() == null) throw bad("Enter the start date.", "START");
        if (r.end() != null && r.end().isBefore(r.start())) throw bad("The end date is before the start date.", "DATES");
        int notice = r.noticeDays() == null ? 60 : r.noticeDays();
        if (notice < 0 || notice > 365) throw bad("Notice is between 0 and 365 days.", "NOTICE");
        for (Mandate m : mandates(t)) {
            boolean sameScope = m.ownerId().equals(r.ownerId()) && (m.propertyId() == null || r.propertyId() == null || m.propertyId().equals(r.propertyId()));
            if (sameScope && "ACTIVE".equals(m.status()) && TrustRules.overlaps(m.start(), m.end(), r.start(), r.end()))
                throw new HandyFlowException("This owner already has a live mandate for that property in those dates. End it first.", HttpStatus.CONFLICT, "MANDATE_OVERLAP");
        }
        jdbc.update("INSERT INTO property_owner_mandates (id, tenant_id, owner_id, property_id, kind, start_date, end_date, notice_days, commission_pct, letting_fee, document_ref, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), r.ownerId(), r.propertyId(), kind, Date.valueOf(r.start()), r.end() == null ? null : Date.valueOf(r.end()), notice, r.commissionPct(), r.lettingFee(), blank(r.documentRef()), user);
        return mandates(t);
    }

    @Transactional
    public List<Mandate> endMandate(TenantId t, UUID id, LocalDate on, String reason) {
        if (reason == null || reason.trim().length() < 3) throw bad("Write why the mandate is ending.", "REASON");
        if (jdbc.update("UPDATE property_owner_mandates SET status = 'ENDED', ended_on = ?, ended_reason = ? WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", Date.valueOf(on == null ? LocalDate.now() : on), reason.trim(), id, t.getValue()) == 0)
            throw new ResourceNotFoundException("Mandate", id.toString());
        return mandates(t);
    }

    // ── Trust reconciliation ────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Rec> recs(TenantId t) {
        return jdbc.queryForList("SELECT id FROM property_trust_recs WHERE tenant_id = ? ORDER BY as_of DESC LIMIT 36", UUID.class, t.getValue()).stream().map(this::rec).toList();
    }

    /** Works out the trust figures as at a date, from the owners' trust summary and the deposit register, and compares them with the bank balance entered. Can be redone until signed off. */
    @Transactional
    public Rec prepare(TenantId t, RecRequest r, UUID user) {
        requireWholeBook(t);
        if (r.asOf() == null || r.asOf().isAfter(LocalDate.now())) throw bad("Choose a date that is today or earlier.", "DATE");
        if (r.bankBalance() == null) throw bad("Enter the closing balance on the trust account's bank statement.", "BANK");
        List<RecItemRequest> items = r.items() == null ? List.of() : r.items();
        for (RecItemRequest i : items) {
            if (i.kind() == null || !Set.of("DEPOSIT_IN_TRANSIT", "UNPRESENTED_PAYMENT", "OTHER_ADD", "OTHER_LESS").contains(i.kind())) throw bad("A reconciling item has an unknown type.", "ITEM_KIND");
            if (i.amount() == null || i.amount().signum() <= 0) throw bad("A reconciling item must be more than zero.", "ITEM_AMOUNT");
            if (i.description() == null || i.description().trim().length() < 3) throw bad("Describe each reconciling item.", "ITEM_TEXT");
        }
        List<Map<String, Object>> existing = jdbc.queryForList("SELECT id, status FROM property_trust_recs WHERE tenant_id = ? AND as_of = ? FOR UPDATE", t.getValue(), Date.valueOf(r.asOf()));
        if (!existing.isEmpty() && "SIGNED_OFF".equals(existing.get(0).get("status"))) throw new HandyFlowException("That date is already signed off.", HttpStatus.CONFLICT, "SIGNED");

        List<PropertyOwnerService.TrustRow> rows = owners.trust(t, r.asOf());
        BigDecimal ownersLedger = BigDecimal.ZERO, depositsActive = BigDecimal.ZERO;
        List<OwnerLine> lines = new ArrayList<>();
        for (PropertyOwnerService.TrustRow x : rows) {
            ownersLedger = ownersLedger.add(x.payoutsOwing()).add(x.reservesHeld()).add(x.thisMonthCollected());
            depositsActive = depositsActive.add(x.depositsHeld());
            lines.add(new OwnerLine(x.owner(), x.payoutsOwing(), x.reservesHeld(), x.thisMonthCollected(), x.depositsHeld(), x.required()));
        }
        BigDecimal register = deposits.register(t).stream().map(d -> d.held() == null ? BigDecimal.ZERO : d.held()).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);
        BigDecimal net = TrustRules.itemsNet(items.stream().map(i -> new TrustRules.Item(i.kind(), i.amount())).toList());
        BigDecimal adjusted = TrustRules.adjustedBank(r.bankBalance(), net);
        BigDecimal ledgerTotal = ownersLedger.add(register).setScale(2);
        BigDecimal diff = TrustRules.difference(adjusted, ledgerTotal);
        BigDecimal depDiff = register.subtract(depositsActive).setScale(2);
        String detail;
        try { detail = mapper.getObject().writeValueAsString(lines); } catch (Exception e) { throw new IllegalStateException("Could not save the owner lines", e); }

        UUID id;
        if (existing.isEmpty()) {
            id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO property_trust_recs (id, tenant_id, as_of, bank_balance, items_net, adjusted_bank, owners_ledger, deposits_ledger, ledger_total, deposit_register, bank_difference, deposit_difference, detail, note, prepared_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""", id, t.getValue(), Date.valueOf(r.asOf()), r.bankBalance(), net, adjusted, ownersLedger.setScale(2), depositsActive.setScale(2), ledgerTotal, register, diff, depDiff, detail, blank(r.note()), user);
        } else {
            id = (UUID) existing.get(0).get("id");
            jdbc.update("""
                    UPDATE property_trust_recs SET bank_balance = ?, items_net = ?, adjusted_bank = ?, owners_ledger = ?, deposits_ledger = ?, ledger_total = ?, deposit_register = ?, bank_difference = ?, deposit_difference = ?, detail = ?, note = ?, prepared_by = ?
                     WHERE id = ?""", r.bankBalance(), net, adjusted, ownersLedger.setScale(2), depositsActive.setScale(2), ledgerTotal, register, diff, depDiff, detail, blank(r.note()), user, id);
            jdbc.update("DELETE FROM property_trust_rec_items WHERE rec_id = ?", id);
        }
        for (RecItemRequest i : items)
            jdbc.update("INSERT INTO property_trust_rec_items (id, tenant_id, rec_id, kind, amount, description) VALUES (?,?,?,?,?,?)", UUID.randomUUID(), t.getValue(), id, i.kind(), i.amount(), i.description().trim());
        return rec(id);
    }

    /** A different person signs off. A difference needs a written explanation. */
    @Transactional
    public Rec signOff(TenantId t, UUID id, String note, UUID user) {
        requireWholeBook(t);
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_trust_recs WHERE id = ? AND tenant_id = ? FOR UPDATE", id, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Reconciliation", id.toString());
        Map<String, Object> m = r.get(0);
        if ("SIGNED_OFF".equals(m.get("status"))) throw new HandyFlowException("Already signed off.", HttpStatus.CONFLICT, "SIGNED");
        String problem = TrustRules.signOffProblem((BigDecimal) m.get("bank_difference"), note != null && !note.isBlank() ? note : (String) m.get("note"));
        if (problem != null) throw bad(problem, "DIFFERENCE");
        separation.require(t, "PROPERTY_APPROVE", (UUID) m.get("prepared_by"), user, "You cannot sign off a reconciliation you prepared yourself", "PROPERTY_TRUST_REC", id, "Trust reconciliation");
        jdbc.update("UPDATE property_trust_recs SET status = 'SIGNED_OFF', signed_by = ?, signed_at = now(), note = COALESCE(?, note) WHERE id = ?", user, blank(note), id);
        return rec(id);
    }

    private Rec rec(UUID id) {
        Rec base = jdbc.queryForObject("""
                SELECT id, as_of, bank_balance, items_net, adjusted_bank, owners_ledger, deposits_ledger, ledger_total, deposit_register, bank_difference, deposit_difference, note, status, detail, signed_at
                  FROM property_trust_recs WHERE id = ?""",
                (rs, i) -> new Rec(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9),
                        rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getString(12), rs.getString(13), TrustRules.shortfall(rs.getBigDecimal(10)), List.of(), rs.getString(14), rs.getObject(15, OffsetDateTime.class)), id);
        List<RecItem> items = jdbc.query("SELECT id, kind, amount, description FROM property_trust_rec_items WHERE rec_id = ? ORDER BY description", (rs, i) -> new RecItem(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4)), id);
        return new Rec(base.id(), base.asOf(), base.bankBalance(), base.itemsNet(), base.adjustedBank(), base.ownersLedger(), base.depositsLedger(), base.ledgerTotal(), base.depositRegister(), base.bankDifference(), base.depositDifference(),
                base.note(), base.status(), base.shortfall(), items, base.detail(), base.signedAt());
    }

    // ── Audit pack ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pack pack(TenantId t, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) throw bad("Choose a period with a start and an end.", "PERIOD");
        List<Mandate> mandates = mandates(t);
        List<Rec> recs = jdbc.queryForList("SELECT id FROM property_trust_recs WHERE tenant_id = ? AND as_of BETWEEN ? AND ? ORDER BY as_of", UUID.class, t.getValue(), Date.valueOf(from), Date.valueOf(to)).stream().map(this::rec).toList();
        List<Map<String, Object>> statements = jdbc.queryForList("""
                SELECT o.name AS owner, s.period_year AS year, s.period_month AS month, s.number, s.collected, s.commission_excl + s.commission_vat AS commission, s.expenses, s.payout, s.status, s.paid_on, s.paid_reference
                  FROM property_owner_statements s JOIN property_owners o ON o.id = s.owner_id
                 WHERE s.tenant_id = ? AND make_date(s.period_year, s.period_month, 1) BETWEEN date_trunc('month', ?::date) AND ? ORDER BY o.name, s.period_year, s.period_month""", t.getValue(), Date.valueOf(from), Date.valueOf(to));
        List<Map<String, Object>> deps = deposits.register(t).stream().map(d -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("lessee", d.lessee()); row.put("unit", d.unit()); row.put("required", d.required()); row.put("held", d.held()); row.put("interest", d.interest()); row.put("status", d.status()); row.put("refundOverdue", d.refundOverdue());
            return row;
        }).toList();
        List<String> ex = new ArrayList<>();
        LocalDate cur = from.withDayOfMonth(1);
        Set<LocalDate> done = new HashSet<>();
        for (Rec r : recs) done.add(r.asOf().withDayOfMonth(1));
        for (; !cur.isAfter(to.withDayOfMonth(1)); cur = cur.plusMonths(1)) if (!done.contains(cur)) ex.add("No trust reconciliation for " + cur.getYear() + "-" + String.format("%02d", cur.getMonthValue()) + ".");
        for (Rec r : recs) {
            if (r.shortfall()) ex.add("Trust shortfall of R" + r.bankDifference().negate() + " at " + r.asOf() + ".");
            if ("DRAFT".equals(r.status())) ex.add("Reconciliation at " + r.asOf() + " is not signed off.");
        }
        for (Mandate m : mandates) {
            if ("EXPIRED".equals(m.state())) ex.add("Mandate for " + m.owner() + " ran out on " + m.end() + " and was not ended.");
            if ("EXPIRING".equals(m.state())) ex.add("Mandate for " + m.owner() + " ends on " + m.end() + ".");
        }
        for (Map<String, Object> d : deps) if (Boolean.TRUE.equals(d.get("refundOverdue"))) ex.add("Deposit refund overdue for " + d.get("lessee") + " (" + d.get("unit") + ").");
        Integer noMandate = jdbc.queryForObject("""
                SELECT count(DISTINCT p.owner_id) FROM properties p WHERE p.tenant_id = ? AND p.owner_id IS NOT NULL
                   AND NOT EXISTS (SELECT 1 FROM property_owner_mandates m WHERE m.owner_id = p.owner_id AND m.status = 'ACTIVE' AND (m.property_id IS NULL OR m.property_id = p.id))""", Integer.class, t.getValue());
        if (noMandate != null && noMandate > 0) ex.add(noMandate + " owner(s) have properties with no active mandate on record.");
        return new Pack(from, to, mandates, recs, statements, deps, ex);
    }

    // ── Auditor links ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AuditorLink> links(TenantId t) {
        return jdbc.query("""
                SELECT l.id, l.name, l.email, l.from_date, l.to_date, l.expires_at, l.revoked_at IS NOT NULL, (SELECT count(*) FROM property_auditor_views v WHERE v.link_id = l.id)
                  FROM property_auditor_links l WHERE l.tenant_id = ? ORDER BY l.created_at DESC""",
                (rs, i) -> new AuditorLink(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getObject(6, OffsetDateTime.class), rs.getBoolean(7), rs.getLong(8)), t.getValue());
    }

    @Transactional
    public void inviteAuditor(TenantId t, AuditorLinkRequest r, UUID user) {
        if (r.name() == null || r.name().trim().length() < 2) throw bad("Enter the auditor's name.", "NAME");
        if (r.email() == null || !r.email().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw bad("Enter a valid email address.", "EMAIL");
        if (r.from() == null || r.to() == null || r.to().isBefore(r.from())) throw bad("Choose the period the auditor may see.", "PERIOD");
        String token = LeaseSigningRules.newToken();
        jdbc.update("INSERT INTO property_auditor_links (id, tenant_id, name, email, token_hash, from_date, to_date, expires_at, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), r.name().trim(), r.email().trim(), hash(token), Date.valueOf(r.from()), Date.valueOf(r.to()), Timestamp.from(Instant.now().plus(LINK_DAYS, ChronoUnit.DAYS)), user);
        String body = "<p>Hello " + esc(r.name()) + ",</p><p>You have been given read-only access to the trust and mandate records for " + r.from() + " to " + r.to() + ".</p><p><a href=\"" + baseUrl + "/trust-audit/" + token
                + "\">Open the records</a></p><p>The link works for " + LINK_DAYS + " days. Every visit is logged.</p>";
        try { email.send(r.email().trim(), "Trust account records for audit", body); } catch (Exception ignored) { /* the link can be re-sent by making a new one */ }
    }

    @Transactional
    public void revoke(TenantId t, UUID id) {
        if (jdbc.update("UPDATE property_auditor_links SET revoked_at = now() WHERE id = ? AND tenant_id = ? AND revoked_at IS NULL", id, t.getValue()) == 0) throw new ResourceNotFoundException("Link", id.toString());
    }

    /** What the auditor sees through the link: the pack for the period on the link, nothing else. Each visit is logged. */
    @Transactional
    public Pack openAsAuditor(String token, String ip) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT id, tenant_id, from_date, to_date, expires_at, revoked_at FROM property_auditor_links WHERE token_hash = ?", hash(token == null ? "" : token));
        if (r.isEmpty()) throw new HandyFlowException("This link is not valid.", HttpStatus.NOT_FOUND, "LINK");
        Map<String, Object> l = r.get(0);
        if (l.get("revoked_at") != null) throw new HandyFlowException("This link was withdrawn.", HttpStatus.GONE, "LINK");
        if (((Timestamp) l.get("expires_at")).toInstant().isBefore(Instant.now())) throw new HandyFlowException("This link has expired.", HttpStatus.GONE, "LINK");
        UUID tenant = (UUID) l.get("tenant_id");
        jdbc.update("INSERT INTO property_auditor_views (id, tenant_id, link_id, ip) VALUES (?,?,?,?)", UUID.randomUUID(), tenant, l.get("id"), ip);
        return pack(TenantId.of(tenant), ((Date) l.get("from_date")).toLocalDate(), ((Date) l.get("to_date")).toLocalDate());
    }

    /** The trust account covers every owner. Someone limited to some properties would see only part of it, so they may not prepare or sign it off. */
    private void requireWholeBook(TenantId t) {
        if (!scope.allowed(t).isEmpty()) throw new HandyFlowException("The trust reconciliation covers all properties. Someone limited to some properties cannot prepare or sign it off.", HttpStatus.FORBIDDEN, "SCOPE");
    }

    private static String hash(String token) { return LeaseSigningRules.sha256("auditor-link-token:" + token); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
