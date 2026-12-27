package za.co.handyflow.platform.privacy.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Closing a company. An owner asks, a second person confirms, and then 30 days pass in which everything works as before and any owner can stop it with one click.
 * On the day the company can no longer be opened. Nothing is deleted by it: the records go when their time in the retention schedule has come.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Closures {

    /** @param onlyOwner nobody else can confirm, so the same person confirms once more
     *  @param youMayConfirm the person who looks may be the second person */
    public record Closure(UUID id, String state, String askedBy, Instant askedAt, String reason, String confirmedBy, Instant confirmedAt, Instant closesAt, String cancelledBy, Instant cancelledAt, boolean onlyOwner, boolean youMayConfirm) {}

    public static final int DAYS = 30;

    private final JdbcTemplate jdbc;
    private final People people;
    private final PlatformStaffFacade staff;

    @Autowired(required = false)
    private SchedulerLease lease;
    @Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String webApp;

    /** The request that is open, or the last one. */
    @Transactional(readOnly = true)
    public Optional<Closure> current(UUID tenant, UUID viewer) {
        return jdbc.query("SELECT * FROM company_closures WHERE tenant_id = ? ORDER BY asked_at DESC LIMIT 1", (rs, i) -> {
            UUID by = rs.getObject("asked_by", UUID.class);
            boolean asked = "ASKED".equals(rs.getString("state")), alone = asked && !people.anotherThan(tenant, by);
            return new Closure(rs.getObject("id", UUID.class), rs.getString("state"), rs.getString("asked_name"), CompanyExports.at(rs.getTimestamp("asked_at")), rs.getString("reason"), rs.getString("confirmed_name"), CompanyExports.at(rs.getTimestamp("confirmed_at")),
                    CompanyExports.at(rs.getTimestamp("closes_at")), rs.getString("cancelled_name"), CompanyExports.at(rs.getTimestamp("cancelled_at")), rs.getBoolean("only_owner") || alone, asked && (alone || !by.equals(viewer)));
        }, tenant).stream().findFirst();
    }

    @Transactional
    public Closure ask(UUID tenant, Me me, String companyName, String reason) {
        if (!people.owner(tenant, me.id())) throw People.refuse(HttpStatus.FORBIDDEN, "OWNER_ONLY", "Only an owner can ask to close the company.");
        named(tenant, companyName);
        String why = reason == null || reason.isBlank() ? null : reason.strip().substring(0, Math.min(500, reason.strip().length()));
        try { jdbc.update("INSERT INTO company_closures (tenant_id, asked_by, asked_name, reason) VALUES (?, ?, ?, ?)", tenant, me.id(), me.name(), why); }
        catch (DuplicateKeyException e) { throw People.refuse(HttpStatus.CONFLICT, "CLOSURE_OPEN", "Somebody asked for this already."); }
        write(tenant, me, "CLOSURE_ASKED", why == null ? Map.of() : Map.of("reason", why));
        tell(tenant, "Somebody asked to close your company in HandyFlow", "<p>" + who(me) + " asked HandyFlow to close your company. A second person must confirm it. Nothing happens until then.</p>");
        return current(tenant, me.id()).orElseThrow();
    }

    @Transactional
    public Closure confirm(UUID tenant, Me me, String companyName) {
        Map<String, Object> c = open(tenant);
        if (!"ASKED".equals(c.get("state"))) throw People.refuse(HttpStatus.CONFLICT, "ALREADY_CONFIRMED", "This is confirmed already.");
        named(tenant, companyName);
        boolean same = me.id().equals(c.get("asked_by"));
        if (same && people.anotherThan(tenant, me.id())) throw People.refuse(HttpStatus.FORBIDDEN, "SECOND_PERSON", "Someone else must confirm what you asked for.");
        // Read back, not worked out here: the day is the database's.
        Instant day = jdbc.queryForObject("UPDATE company_closures SET state = 'WAITING', confirmed_by = ?, confirmed_name = ?, confirmed_at = now(), only_owner = ?, closes_at = now() + make_interval(days => ?) WHERE id = ? RETURNING closes_at",
                (rs, i) -> rs.getTimestamp(1).toInstant(), me.id(), me.name(), same, DAYS, c.get("id"));
        String on = date(day);
        write(tenant, me, "CLOSURE_CONFIRMED", Map.of("closesAt", day.toString(), "onlyOwner", same));
        staff.tell("COMPANY_CLOSING", people.company(tenant) + " will close on " + on, "Confirmed by " + (same ? "the only owner" : "a second person") + ". It can be stopped until then.", tenant);
        tell(tenant, "Your company closes in HandyFlow on " + on, "<p>" + who(me) + " confirmed that your company will be closed on <b>" + on + "</b>. Until then everything works as before, and any owner can stop this.</p>"
                + "<p>Download a copy of all your data before that day. Afterwards nobody can sign in.</p>");
        return current(tenant, me.id()).orElseThrow();
    }

    /** Until the last second of the 30 days, by anybody who holds the right. No second person: stopping harms nobody. */
    @Transactional
    public Closure cancel(UUID tenant, Me me) {
        Map<String, Object> c = open(tenant);
        int n = jdbc.update("UPDATE company_closures SET state = 'CANCELLED', cancelled_by = ?, cancelled_name = ?, cancelled_at = now() WHERE id = ? AND (state = 'ASKED' OR state = 'WAITING' AND closes_at > now())", me.id(), me.name(), c.get("id"));
        if (n == 0) throw People.refuse(HttpStatus.CONFLICT, "TOO_LATE", "The 30 days are over. Contact HandyFlow.");
        write(tenant, me, "CLOSURE_CANCELLED", Map.of());
        if ("WAITING".equals(c.get("state"))) staff.tell("COMPANY_CLOSING", people.company(tenant) + " stays", "The closure was stopped.", tenant);
        tell(tenant, "Your company stays open in HandyFlow", "<p>" + who(me) + " stopped the closing of your company. Nothing has changed.</p>");
        return current(tenant, me.id()).orElseThrow();
    }

    /** Every hour. */
    @Scheduled(cron = "0 25 * * * *", zone = "Africa/Johannesburg")
    public void closeDue() { SchedulerLease.runInTransaction(lease, "privacy.Closures.closeDue", Duration.ofMinutes(20), this::closeDueNow); }

    void closeDueNow() {
        for (Map<String, Object> c : jdbc.queryForList("UPDATE company_closures SET reminded_at = now() WHERE state = 'WAITING' AND reminded_at IS NULL AND closes_at BETWEEN now() AND now() + interval '7 days' RETURNING tenant_id, closes_at")) {
            String on = date(((java.sql.Timestamp) c.get("closes_at")).toInstant());
            tell((UUID) c.get("tenant_id"), "Your company closes in HandyFlow on " + on, "<p>This is the last reminder. After <b>" + on + "</b> nobody can sign in. Any owner can still stop it, and can still download a copy of all data.</p>");
        }
        for (Map<String, Object> c : jdbc.queryForList("SELECT id, tenant_id FROM company_closures WHERE state = 'WAITING' AND closes_at <= now() FOR UPDATE SKIP LOCKED")) close((UUID) c.get("id"), (UUID) c.get("tenant_id"));
    }

    /** The door is shut and nothing is removed: accounts, records, files and unpaid invoices stay as they are. */
    private void close(UUID id, UUID tenant) {
        List<String> to = people.addresses(tenant);
        jdbc.update("UPDATE company_closures SET state = 'CLOSED', closed_at = now() WHERE id = ?", id);
        jdbc.update("UPDATE tenants SET status = 'CANCELLED', token_version = token_version + 1, version = version + 1, updated_at = now() WHERE id = ?", tenant);
        jdbc.update("UPDATE subscriptions SET status = 'CANCELLED', cancelled_at = now(), cancellation_reason = 'The company was closed', version = version + 1, updated_at = now() WHERE tenant_id = ? AND status <> 'CANCELLED'", tenant);
        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE tenant_id = ? AND revoked_at IS NULL", tenant);
        EntitlementChanges.of(tenant);
        PrivacyLog.write(jdbc, tenant, null, "HandyFlow", "COMPANY_CLOSED", "COMPANY", tenant, people.company(tenant), Map.of());
        staff.audit(PlatformStaffFacade.SYSTEM_ID, PlatformStaffFacade.SYSTEM_EMAIL, "COMPANY_CLOSED", "TENANT", tenant.toString(), people.company(tenant), new HashMap<>(Map.of("closureId", id.toString())));
        staff.tell("COMPANY_CLOSING", people.company(tenant) + " is closed", "The 30 days are over. Look at unpaid invoices. The records stay until the retention schedule removes them.", tenant);
        log.info("[Privacy] company {} closed, {} owners to tell", tenant, to.size());
        tell(tenant, "Your company is closed in HandyFlow", "<p>Nobody can sign in any more. Records that the law asks HandyFlow or you to keep stay for that time and are then removed. If this is a mistake, answer this message.</p>");
    }

    private Map<String, Object> open(UUID tenant) {
        return jdbc.queryForList("SELECT id, state, asked_by FROM company_closures WHERE tenant_id = ? AND state IN ('ASKED', 'WAITING') FOR UPDATE", tenant).stream().findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Nobody has asked to close this company."));
    }

    private void named(UUID tenant, String typed) {
        String name = people.company(tenant);
        if (typed == null || !typed.strip().equalsIgnoreCase(name.strip())) throw People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "NAME_DIFFERS", "Type the name of the company as it is written here: " + name);
    }

    private void write(UUID tenant, Me me, String action, Map<String, ?> details) { PrivacyLog.write(jdbc, tenant, me.id(), me.name(), action, "COMPANY", tenant, people.company(tenant), details); }

    private void tell(UUID tenant, String subject, String html) { CompanyExports.afterCommit(() -> people.tell(tenant, subject, html, "Open Privacy and data", FrontendLinks.to(webApp, "/settings/privacy"))); }

    private static String who(Me me) { return HtmlUtils.htmlEscape(me.name() == null || me.name().isBlank() ? "An owner" : me.name()); }

    private static String date(Instant t) { return t.atZone(BusinessTime.DEFAULT_ZONE).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)); }
}
