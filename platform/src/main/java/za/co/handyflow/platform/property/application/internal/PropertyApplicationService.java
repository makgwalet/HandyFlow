package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.ApplicationRules;
import za.co.handyflow.platform.shared.EncryptedValue;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

/** Listings, applications, consent-based screening through providers, decisions, and clearing old declined applications (PR-28). */
@Service
@RequiredArgsConstructor
public class PropertyApplicationService {

    public record Listing(UUID id, UUID unitId, String unit, String property, String title, String description, BigDecimal monthlyRent, LocalDate availableFrom, String status, String token, long applications) {}
    public record ListingRequest(UUID unitId, String title, String description, BigDecimal monthlyRent, LocalDate availableFrom) {}
    public record Application(UUID id, UUID listingId, String unit, String applicant, String email, String phone, String idMasked, String employer, BigDecimal monthlyIncome, String status,
                              boolean consent, UUID leaseId, String decisionNote, OffsetDateTime createdAt, List<Check> checks) {}
    public record Check(UUID id, String provider, String kind, Integer score, String outcome, String reportRef, String note, OffsetDateTime runAt) {}
    public record CheckRequest(String kind, String provider, String score, String reportRef, String note) {}
    public record PublicListing(String title, String description, BigDecimal monthlyRent, LocalDate availableFrom, String property, boolean open) {}
    public record PublicApply(String name, String email, String phone, String idNumber, String employer, BigDecimal monthlyIncome, boolean consent) {}
    public record Provider(String key, String label) {}

    private static final SecureRandom RNG = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;
    private final List<ScreeningProvider> providers;

    // ── Listings ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Listing> listings(TenantId t) {
        return jdbc.query("""
                SELECT l.id, l.unit_id, u.unit_number, p.name, l.title, l.description, l.monthly_rent, l.available_from, l.status, l.token,
                       (SELECT count(*) FROM property_applications a WHERE a.listing_id = l.id)
                  FROM property_listings l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE l.tenant_id = ? ORDER BY l.created_at DESC""",
                (rs, i) -> new Listing(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7),
                        rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getString(9), rs.getString(10), rs.getLong(11)), t.getValue());
    }

    @Transactional
    public List<Listing> addListing(TenantId t, ListingRequest r, UUID user) {
        if (r.title() == null || r.title().isBlank()) throw bad("Give the listing a title.", "TITLE");
        if (r.monthlyRent() == null || r.monthlyRent().signum() <= 0) throw bad("Enter the monthly rent.", "RENT");
        if (jdbc.queryForObject("SELECT count(*) FROM property_units WHERE id = ? AND tenant_id = ?", Integer.class, r.unitId(), t.getValue()) == 0) throw new ResourceNotFoundException("Unit", String.valueOf(r.unitId()));
        byte[] b = new byte[18]; RNG.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        try {
            jdbc.update("INSERT INTO property_listings (id, tenant_id, unit_id, title, description, monthly_rent, available_from, token, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), r.unitId(), r.title().trim(), blank(r.description()), r.monthlyRent(), r.availableFrom() == null ? null : java.sql.Date.valueOf(r.availableFrom()), token, user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("This unit already has a listing. Close it first.", HttpStatus.CONFLICT, "LISTING_EXISTS");
        }
        return listings(t);
    }

    @Transactional
    public List<Listing> setListingStatus(TenantId t, UUID id, String status) {
        if (!Set.of("PUBLISHED", "CLOSED", "DRAFT").contains(status)) throw bad("Choose published, draft or closed.", "STATUS");
        if (jdbc.update("UPDATE property_listings SET status = ? WHERE id = ? AND tenant_id = ? AND status <> 'CLOSED'", status, id, t.getValue()) == 0) throw new ResourceNotFoundException("Listing", id.toString());
        return listings(t);
    }

    /** A plain CSV of published listings that can be sent to a portal or uploaded by hand. */
    @Transactional(readOnly = true)
    public String feedCsv(TenantId t) {
        StringBuilder b = new StringBuilder("Reference,Property,Unit,Title,Monthly rent,Available from,Description,Apply link token\n");
        for (Listing l : listings(t)) if ("PUBLISHED".equals(l.status()))
            b.append(csv(l.id().toString())).append(',').append(csv(l.property())).append(',').append(csv(l.unit())).append(',').append(csv(l.title())).append(',').append(l.monthlyRent().toPlainString()).append(',')
                    .append(l.availableFrom() == null ? "" : l.availableFrom()).append(',').append(csv(l.description())).append(',').append(l.token()).append('\n');
        return b.toString();
    }

    // ── Public side (no sign-in: the tenant comes from the listing's link) ──

    @Transactional(readOnly = true)
    public PublicListing publicListing(String token) {
        List<PublicListing> r = jdbc.query("SELECT l.title, l.description, l.monthly_rent, l.available_from, p.name, l.status FROM property_listings l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id WHERE l.token = ?",
                (rs, i) -> new PublicListing(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate(), rs.getString(5), "PUBLISHED".equals(rs.getString(6))), token);
        if (r.isEmpty()) throw new ResourceNotFoundException("Listing", "link");
        return r.get(0);
    }

    @Transactional
    public void apply(String token, PublicApply a) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT id, tenant_id, unit_id, status FROM property_listings WHERE token = ?", token);
        if (l.isEmpty() || !"PUBLISHED".equals(l.get(0).get("status"))) throw new HandyFlowException("This listing is not taking applications.", HttpStatus.NOT_FOUND, "LISTING_CLOSED");
        if (a.name() == null || a.name().trim().length() < 2) throw bad("Enter your name.", "NAME");
        if (a.email() == null || !a.email().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw bad("Enter a valid email address.", "EMAIL");
        if (a.monthlyIncome() != null && a.monthlyIncome().signum() < 0) throw bad("Income cannot be negative.", "INCOME");
        UUID listing = (UUID) l.get(0).get("id");
        Integer dup = jdbc.queryForObject("SELECT count(*) FROM property_applications WHERE listing_id = ? AND lower(email) = lower(?) AND status IN ('NEW','SCREENING','APPROVED')", Integer.class, listing, a.email().trim());
        if (dup != null && dup > 0) throw new HandyFlowException("You have already applied for this place.", HttpStatus.CONFLICT, "ALREADY_APPLIED");
        jdbc.update("""
                INSERT INTO property_applications (id, tenant_id, listing_id, unit_id, applicant_name, email, phone, id_number, employer, monthly_income, consent_at, consent_text)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""", UUID.randomUUID(), l.get(0).get("tenant_id"), listing, l.get(0).get("unit_id"), a.name().trim(), a.email().trim(), blank(a.phone()),
                a.idNumber() == null || a.idNumber().isBlank() ? null : EncryptedValue.wrap(encryption.encrypt(a.idNumber().trim())), blank(a.employer()), a.monthlyIncome(),
                a.consent() ? java.sql.Timestamp.from(OffsetDateTime.now().toInstant()) : null,
                a.consent() ? "I agree that a credit and reference check may be done on me for this rental application, and that my details are kept for this purpose only." : null);
    }

    // ── Staff side ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Application> applications(TenantId t, UUID listingId) {
        List<Application> out = jdbc.query("""
                SELECT a.id, a.listing_id, (p.name || ' / ' || u.unit_number), a.applicant_name, a.email, a.phone, a.id_number, a.employer, a.monthly_income, a.status, a.consent_at IS NOT NULL, a.lease_id, a.decision_note, a.created_at
                  FROM property_applications a JOIN property_units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE a.tenant_id = ? AND (?::uuid IS NULL OR a.listing_id = ?) ORDER BY a.created_at DESC""",
                (rs, i) -> new Application(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), maskedId(rs.getString(7)), rs.getString(8), rs.getBigDecimal(9),
                        rs.getString(10), rs.getBoolean(11), rs.getObject(12, UUID.class), rs.getString(13), rs.getObject(14, OffsetDateTime.class), List.of()), t.getValue(), listingId, listingId);
        List<Application> full = new ArrayList<>();
        for (Application a : out) full.add(new Application(a.id(), a.listingId(), a.unit(), a.applicant(), a.email(), a.phone(), a.idMasked(), a.employer(), a.monthlyIncome(), a.status(), a.consent(), a.leaseId(), a.decisionNote(), a.createdAt(), checks(a.id())));
        return full;
    }

    public List<Provider> providers() { return providers.stream().map(p -> new Provider(p.key(), p.label())).toList(); }

    /** Runs an affordability check (no consent needed: it uses what the applicant wrote) or a credit/reference check (consent is a hard block). */
    @Transactional
    public List<Application> runCheck(TenantId t, UUID id, CheckRequest r, UUID user) {
        Map<String, Object> a = application(t, id);
        if (!Set.of("NEW", "SCREENING").contains(a.get("status")) && !"APPROVED".equals(a.get("status"))) throw bad("This application is closed.", "APP_STATE");
        String kind = r.kind() == null ? "" : r.kind().toUpperCase();
        if (kind.equals("AFFORDABILITY")) {
            BigDecimal rent = jdbc.queryForObject("SELECT monthly_rent FROM property_listings WHERE id = ?", BigDecimal.class, a.get("listing_id"));
            String outcome = ApplicationRules.affordability((BigDecimal) a.get("monthly_income"), rent, ApplicationRules.DEFAULT_MAX_RENT_SHARE);
            save(t, id, "RULE", "AFFORDABILITY", null, outcome, null, "Rent is checked against " + ApplicationRules.DEFAULT_MAX_RENT_SHARE.movePointRight(2).stripTrailingZeros().toPlainString() + "% of income.", user);
        } else if (kind.equals("CREDIT") || kind.equals("REFERENCE")) {
            String consent = ApplicationRules.consentProblem(a.get("consent_at") == null ? null : ((java.sql.Timestamp) a.get("consent_at")).toInstant().atOffset(java.time.ZoneOffset.UTC));
            if (consent != null) throw new HandyFlowException(consent, HttpStatus.CONFLICT, "NO_CONSENT");
            ScreeningProvider p = providers.stream().filter(x -> x.key().equalsIgnoreCase(r.provider() == null ? "MANUAL" : r.provider())).findFirst()
                    .orElseThrow(() -> bad("That provider is not set up.", "PROVIDER"));
            String idPlain = a.get("id_number") == null ? null : plain((String) a.get("id_number"));
            ScreeningProvider.Result res;
            try { res = p.run(new ScreeningProvider.Request((String) a.get("applicant_name"), idPlain, (String) a.get("email"), (BigDecimal) a.get("monthly_income"), r.score(), r.reportRef())); }
            catch (IllegalArgumentException e) { throw bad(e.getMessage(), "CHECK"); }
            save(t, id, p.key(), kind, res.score(), res.outcome(), res.reportRef(), blank(r.note()) != null ? r.note().trim() : res.note(), user);
        } else throw bad("Choose affordability, credit or reference.", "KIND");
        if ("NEW".equals(a.get("status"))) jdbc.update("UPDATE property_applications SET status = 'SCREENING' WHERE id = ?", id);
        return applications(t, (UUID) a.get("listing_id"));
    }

    @Transactional
    public List<Application> decide(TenantId t, UUID id, String to, String note, boolean isApprover, UUID user) {
        Map<String, Object> a = application(t, id);
        String target = to == null ? "" : to.toUpperCase();
        if (!ApplicationRules.canMove((String) a.get("status"), target)) throw new HandyFlowException("This application cannot move from " + a.get("status") + " to " + target + ".", HttpStatus.CONFLICT, "APP_STATE");
        if (target.equals("APPROVED")) {
            List<String> latest = jdbc.queryForList("""
                    SELECT DISTINCT ON (kind) outcome FROM property_application_checks WHERE application_id = ? ORDER BY kind, run_at DESC""", String.class, id);
            String problem = ApplicationRules.approvalProblem(latest, note);
            // a failed check can only be overridden by an approver, with a written reason
            if (problem != null && latest.contains("FAIL") && isApprover && note != null && note.trim().length() >= 5) problem = null;
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "APPROVAL");
        }
        if (target.equals("DECLINED") && (note == null || note.trim().length() < 3)) throw bad("Write the reason for declining.", "REASON");
        jdbc.update("UPDATE property_applications SET status = ?, decision_note = ?, decided_by = ?, decided_at = now() WHERE id = ?", target, blank(note), user, id);
        return applications(t, (UUID) a.get("listing_id"));
    }

    /** Records which lease was made for an approved application. The lease itself is made on the lease screen, with these details. */
    @Transactional
    public List<Application> linkLease(TenantId t, UUID id, UUID leaseId) {
        Map<String, Object> a = application(t, id);
        if (!ApplicationRules.canMove((String) a.get("status"), "CONVERTED")) throw new HandyFlowException("Only an approved application can be linked to a lease.", HttpStatus.CONFLICT, "APP_STATE");
        if (jdbc.queryForObject("SELECT count(*) FROM leases WHERE id = ? AND tenant_id = ?", Integer.class, leaseId, t.getValue()) == 0) throw new ResourceNotFoundException("Lease", leaseId.toString());
        jdbc.update("UPDATE property_applications SET status = 'CONVERTED', lease_id = ? WHERE id = ?", leaseId, id);
        jdbc.update("UPDATE property_listings SET status = 'CLOSED' WHERE id = ?", a.get("listing_id"));
        return applications(t, (UUID) a.get("listing_id"));
    }

    /** Deletes declined or withdrawn applications kept longer than 180 days, with their checks. Returns how many were removed. */
    @Transactional
    public int purgeOld(TenantId t) {
        List<UUID> old = jdbc.query("SELECT id, status, decided_at FROM property_applications WHERE tenant_id = ? AND status IN ('DECLINED','WITHDRAWN') AND decided_at IS NOT NULL",
                (rs, i) -> ApplicationRules.purgeable(rs.getString(2), rs.getObject(3, OffsetDateTime.class), OffsetDateTime.now()) ? rs.getObject(1, UUID.class) : null, t.getValue()).stream().filter(Objects::nonNull).toList();
        for (UUID id : old) {
            jdbc.update("DELETE FROM property_application_checks WHERE application_id = ?", id);
            jdbc.update("DELETE FROM property_applications WHERE id = ?", id);
        }
        return old.size();
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private void save(TenantId t, UUID appId, String provider, String kind, Integer score, String outcome, String ref, String note, UUID user) {
        jdbc.update("INSERT INTO property_application_checks (id, tenant_id, application_id, provider, kind, score, outcome, report_ref, note, run_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), appId, provider, kind, score, outcome, blank(ref), note, user);
    }

    private List<Check> checks(UUID appId) {
        return jdbc.query("SELECT id, provider, kind, score, outcome, report_ref, note, run_at FROM property_application_checks WHERE application_id = ? ORDER BY run_at DESC",
                (rs, i) -> new Check(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), (Integer) rs.getObject(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getObject(8, OffsetDateTime.class)), appId);
    }

    private Map<String, Object> application(TenantId t, UUID id) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_applications WHERE id = ? AND tenant_id = ? FOR UPDATE", id, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Application", id.toString());
        return r.get(0);
    }

    private String plain(String stored) { return EncryptedValue.isEncrypted(stored) ? encryption.decrypt(EncryptedValue.unwrap(stored)) : stored; }
    private String maskedId(String stored) { return stored == null ? null : ApplicationRules.maskId(plain(stored)); }
    private static String csv(String s) { return s == null ? "" : "\"" + s.replace("\"", "\"\"") + "\""; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
