package za.co.handyflow.platform.admin.application.internal;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.SupportAccessFacade;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ModulePaths;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.SupportGate;
import za.co.handyflow.platform.shared.TenantSession;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Date;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The only way for HandyFlow staff to see a company's records. A session names a ticket, a reason and the modules, lasts at most 60 minutes and only looks. The company's owners get an email,
 * the company sees the session and every address that was opened, and the database is asked on each request, so an ended session is closed at the next click.
 * <p>
 * An emergency session is for a live incident: someone else agrees first, it is reviewed within five working days by someone other than the person who used it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupportSessions implements SupportGate, SupportAccessFacade {

    public record Staff(UUID id, String email, String name) {}

    /** @param minutes 5 to 60 */
    public record Open(String tenantSlug, String ticket, String reason, List<String> modules, Integer minutes) {}
    public record Emergency(String tenantSlug, String reason, List<String> modules, List<String> shows, Integer minutes) {}

    public record Session(UUID id, String kind, String state, UUID tenantId, String tenantName, String tenantSlug, UUID staffId, String staffEmail, String ticket, String reason, List<String> modules, List<String> shows, int minutes,
                          Instant askedAt, Instant startedAt, Instant expiresAt, Instant endedAt, String endedBy, String approvedEmail, String refusedReason, Instant toldAt, int toldTo, String tellProblem,
                          LocalDate reviewDue, String reviewedEmail, Instant reviewedAt, String reviewNotes, boolean open) {}

    /** What the web app gets for the one-time code. */
    public record View(String token, UUID session, UUID tenantId, String company, String staff, Instant until, List<String> modules, List<String> hidden, List<String> permissions) {}

    private static final Duration CODE_LIVES = Duration.ofSeconds(60), ASK_LIVES = Duration.ofMinutes(60);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final ModulePaths modulePaths;
    private final PlatformStaffFacade staff;
    private final EmailService email;

    @Value("${app.security.jwt.secret}")
    private String companyTokenSecret;
    @Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String webApp;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    // ── A normal session ────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional
    public Session open(Staff me, Open ask, String ip) {
        String ticket = text(ask.ticket(), 3, 60, "Give the number of the ticket that the customer opened.", "TICKET_REQUIRED");
        String reason = text(ask.reason(), 10, 1000, "Say in a sentence what you will look for.", "REASON_REQUIRED");
        Map<String, Object> t = company(ask.tenantSlug());
        List<String> modules = modules(ask.modules());
        int minutes = minutes(ask.minutes());
        closeOverdue();
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM admin_impersonation_sessions WHERE admin_user_id = ? AND tenant_id = ? AND state = 'OPEN' AND expires_at > now())", Boolean.class, me.id(), t.get("id"))))
            throw refuse(HttpStatus.CONFLICT, "SESSION_OPEN", "You already have a session open in this company. End it first.");
        UUID id = insert(me, t, "SUPPORT", "OPEN", ticket, reason, modules, List.of(), minutes, ip);
        audit(me, "SUPPORT_SESSION_OPENED", t, Map.of("sessionId", id.toString(), "ticket", ticket, "reason", reason, "modules", modules, "minutes", minutes));
        return one(id);
    }

    // ── Emergency access ────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional
    public Session askEmergency(Staff me, Emergency ask, String ip) {
        String reason = text(ask.reason(), 20, 1000, "Describe the incident and why it cannot wait, in at least 20 characters.", "REASON_REQUIRED");
        Map<String, Object> t = company(ask.tenantSlug());
        List<String> modules = modules(ask.modules());
        List<String> shows = ask.shows() == null ? List.of() : new TreeSet<>(ask.shows()).stream().toList();
        for (String s : shows) if (!Set.of("HEALTH", "PAYROLL", "IDENTITY").contains(s)) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Unknown kind of data: " + s);
        UUID id = insert(me, t, "EMERGENCY", "ASKED", null, reason, modules, shows, minutes(ask.minutes()), ip);
        audit(me, "EMERGENCY_ACCESS_ASKED", t, Map.of("sessionId", id.toString(), "reason", reason, "modules", modules, "shows", shows));
        staff.tell("EMERGENCY_ACCESS", "Emergency access to " + t.get("name") + " was asked for", me.email() + " needs a second person within 60 minutes. Reason: " + reason, (UUID) t.get("id"));
        return one(id);
    }

    /** The hour begins now. The platform owner hears of it at once, and the company within minutes (the rule is one working day). */
    @Transactional
    public Session approve(Staff me, UUID id) {
        Session s = asked(me, id);
        LocalDate today = BusinessTime.sastToday();
        LocalDate due = SupportRules.workingDaysAfter(today, 5, holidays(today));
        int n = jdbc.update("""
                UPDATE admin_impersonation_sessions SET state = 'OPEN', approved_by = ?, approved_email = ?, approved_at = now(), started_at = now(), expires_at = now() + make_interval(mins => minutes), review_due = ?
                 WHERE id = ? AND state = 'ASKED'""", me.id(), me.email(), due, id);
        if (n == 0) throw refuse(HttpStatus.CONFLICT, "NOT_WAITING", "Somebody else has just decided this.");
        audit(me, "EMERGENCY_ACCESS_APPROVED", company(s.tenantSlug()), Map.of("sessionId", id.toString(), "askedBy", s.staffEmail()));
        staff.tell("EMERGENCY_ACCESS", "Emergency access to " + s.tenantName() + " is open", s.staffEmail() + " asked and " + me.email() + " agreed. It lasts " + s.minutes() + " minutes. Someone else must review it by " + due + ".", s.tenantId());
        return one(id);
    }

    @Transactional
    public Session refuse(Staff me, UUID id, String why) {
        Session s = asked(me, id);
        String reason = text(why, 3, 500, "Say why.", "REASON_REQUIRED");
        jdbc.update("UPDATE admin_impersonation_sessions SET state = 'REFUSED', refused_reason = ? WHERE id = ? AND state = 'ASKED'", reason, id);
        audit(me, "EMERGENCY_ACCESS_REFUSED", company(s.tenantSlug()), Map.of("sessionId", id.toString(), "reason", reason));
        return one(id);
    }

    @Transactional
    public Session review(Staff me, UUID id, String notes) {
        Session s = one(id);
        if (!"EMERGENCY".equals(s.kind()) || s.open() || s.approvedEmail() == null) throw refuse(HttpStatus.CONFLICT, "NOTHING_TO_REVIEW", "Only emergency access that has ended can be reviewed.");
        if (me.id().equals(s.staffId())) throw refuse(HttpStatus.FORBIDDEN, "SECOND_PERSON", "Someone other than the person who used it must review it.");
        if (s.reviewedAt() != null) throw refuse(HttpStatus.CONFLICT, "ALREADY_REVIEWED", "This was reviewed already.");
        String text = text(notes, 20, 5000, "Write what was looked at, whether it was needed and what should change, in at least 20 characters.", "NOTES_REQUIRED");
        jdbc.update("UPDATE admin_impersonation_sessions SET reviewed_by = ?, reviewed_email = ?, reviewed_at = now(), review_notes = ? WHERE id = ? AND reviewed_at IS NULL", me.id(), me.email(), text, id);
        audit(me, "EMERGENCY_ACCESS_REVIEWED", company(s.tenantSlug()), Map.of("sessionId", id.toString()));
        return one(id);
    }

    private Session asked(Staff me, UUID id) {
        closeOverdue();
        Session s = one(id);
        if (!"ASKED".equals(s.state())) throw refuse(HttpStatus.CONFLICT, "NOT_WAITING", "This is not waiting for a decision any more.");
        if (me.id().equals(s.staffId())) throw refuse(HttpStatus.FORBIDDEN, "SECOND_PERSON", "Someone else must decide about your own request.");
        return s;
    }

    // ── Opening the view, and ending it ─────────────────────────────────────────────────────────────────────────────

    /** A link for the person who opened the session. It works once, within a minute. The code stands behind the #, so that no server log holds it. */
    @Transactional
    public String link(Staff me, UUID id) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        int n = jdbc.update("UPDATE admin_impersonation_sessions SET code_hash = ?, code_until = now() + make_interval(secs => ?) WHERE id = ? AND admin_user_id = ? AND state = 'OPEN' AND expires_at > now()",
                sha256(code), (double) CODE_LIVES.toSeconds(), id, me.id());
        if (n == 0) throw refuse(HttpStatus.CONFLICT, "SESSION_ENDED", "This session has ended, or it is not yours.");
        return FrontendLinks.to(webApp, "/support-view#" + code);
    }

    /** No sign-in: the code is the proof. Every wrong code gets the same answer. */
    @Transactional
    public View exchange(String code) {
        List<UUID> found = code == null || code.length() < 40 ? List.of()
                : TenantSession.system("support-view-code", () -> jdbc.queryForList("UPDATE admin_impersonation_sessions SET code_hash = NULL, code_until = NULL WHERE code_hash = ? AND code_until > now() AND state = 'OPEN' AND expires_at > now() RETURNING id", UUID.class, sha256(code)));
        if (found.isEmpty()) throw refuse(HttpStatus.UNAUTHORIZED, "CODE_USED", "This link has been used or is too old. Open the session again from the admin console.");
        Session s = TenantSession.system("support-view-code", () -> one(found.get(0)));
        // Reading rights only. Which addresses are open is decided on each request, in ask().
        List<String> rights = jdbc.queryForList("SELECT name FROM permissions WHERE is_read_only ORDER BY name", String.class);
        String token = Jwts.builder().subject("IMPERSONATION").claim("tenantId", s.tenantId().toString()).claim("tenantSlug", s.tenantSlug()).claim("adminEmail", s.staffEmail()).claim("sessionId", s.id().toString())
                .claim("role", "IMPERSONATION").claim("readOnly", true).claim("permissions", rights).issuedAt(new Date()).expiration(Date.from(s.expiresAt()))
                .signWith(Keys.hmacShaKeyFor(companyTokenSecret.getBytes(StandardCharsets.UTF_8))).compact();
        return new View(token, s.id(), s.tenantId(), s.tenantName(), s.staffEmail(), s.expiresAt(), s.modules(), SupportRules.hidden(TenantSession.system("support-view-code", () -> shown(s.tenantId(), s.shows()))).stream().map(Enum::name).toList(), rights);
    }

    /** By the person, by any colleague who may read the log, or from the banner. Ending twice is fine. */
    @Transactional
    public void end(UUID id, String by) {
        int n = TenantSession.system("support-view-code", () -> jdbc.update("UPDATE admin_impersonation_sessions SET state = 'ENDED', ended_at = now(), ended_by = ?, code_hash = NULL WHERE id = ? AND state = 'OPEN'", by, id));
        if (n > 0) log.info("[Support] session {} ended by {}", id, by);
    }

    // ── Every request ───────────────────────────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public Answer ask(UUID session, UUID tenant, String method, String path) {
        return TenantSession.company(tenant, () -> {
            record Row(String[] modules, String[] shows) {}
            List<Row> found = jdbc.query("SELECT modules, shows FROM admin_impersonation_sessions WHERE id = ? AND tenant_id = ? AND state = 'OPEN' AND expires_at > now()",
                    (rs, i) -> new Row((String[]) rs.getArray(1).getArray(), (String[]) rs.getArray(2).getArray()), session, tenant);
            if (found.isEmpty()) return Answer.closed("SUPPORT_SESSION_ENDED", "This support session has ended.");
            Set<Hidden> hidden = SupportRules.hidden(shown(tenant, List.of(found.get(0).shows())));
            Optional<String> module = modulePaths.moduleFor(path);
            Optional<SupportRules.Refusal> no = SupportRules.refuse(method, path, module, Set.of(found.get(0).modules()), hidden);
            String shownPath = path.length() > 300 ? path.substring(0, 300) : path;
            jdbc.update("""
                    INSERT INTO support_session_views (session_id, tenant_id, path, module, refused) VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (session_id, path, refused) DO UPDATE SET times = support_session_views.times + 1, last_at = now()""",
                    session, tenant, shownPath, SupportRules.moduleOf(path, module).orElse("other"), no.map(SupportRules.Refusal::code).orElse(""));
            return no.map(r -> Answer.closed(r.code(), r.message())).orElseGet(() -> new Answer(null, null, hidden));
        });
    }

    /** What the company allows at this moment, and what an emergency opened. */
    private Set<Hidden> shown(UUID tenant, List<String> byEmergency) {
        EnumSet<Hidden> shown = EnumSet.noneOf(Hidden.class);
        byEmergency.forEach(s -> shown.add(Hidden.valueOf(s)));
        jdbc.queryForList("SELECT DISTINCT shows FROM support_data_permissions WHERE tenant_id = ? AND until_at > now() AND withdrawn_at IS NULL", String.class, tenant).forEach(s -> shown.add(Hidden.valueOf(s)));
        return shown;
    }

    // ── Lists ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private static final String ROW = """
            SELECT s.*, t.name AS company, (s.state = 'OPEN' AND s.expires_at > now()) AS is_open FROM admin_impersonation_sessions s JOIN tenants t ON t.id = s.tenant_id""";

    @Transactional(readOnly = true)
    public List<Session> latest(String tenantSlug, UUID onlyBy) {
        String slug = tenantSlug == null || tenantSlug.isBlank() ? null : tenantSlug;
        return jdbc.query(ROW + " WHERE (?::text IS NULL OR s.tenant_slug = ?) AND (?::uuid IS NULL OR s.admin_user_id = ?::uuid OR s.state = 'ASKED') ORDER BY s.asked_at DESC LIMIT 200", (rs, i) -> session(rs), slug, slug, onlyBy, onlyBy);
    }

    @Transactional(readOnly = true)
    public Session one(UUID id) {
        return jdbc.query(ROW + " WHERE s.id = ?", (rs, i) -> session(rs), id).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Session not found"));
    }

    @Transactional(readOnly = true)
    public List<Look> looks(UUID session) {
        return jdbc.query("SELECT module, path, times, first_at, last_at, refused FROM support_session_views WHERE session_id = ? ORDER BY first_at",
                (rs, i) -> new Look(rs.getString(1), rs.getString(2), rs.getInt(3), at(rs.getTimestamp(4)), at(rs.getTimestamp(5)), rs.getString(6).isEmpty() ? null : rs.getString(6)), session);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Visit> visits(UUID tenantId, Instant before, int limit) {
        return jdbc.query(ROW + " WHERE s.tenant_id = ? AND s.state IN ('OPEN', 'ENDED') AND s.started_at < ? ORDER BY s.started_at DESC LIMIT ?", (rs, i) -> session(rs), tenantId, Timestamp.from(before == null ? Instant.now().plus(Duration.ofDays(1)) : before), Math.max(1, Math.min(limit, 500))).stream()
                .map(s -> new Visit(s.id(), "EMERGENCY".equals(s.kind()), s.staffEmail(), s.approvedEmail(), s.ticket(), s.reason(), s.modules(), s.shows(), s.startedAt(), s.expiresAt(),
                        s.open() ? null : s.endedAt() == null || s.endedAt().isAfter(s.expiresAt()) ? s.expiresAt() : s.endedAt(), s.open(), s.toldAt(),
                        !"EMERGENCY".equals(s.kind()) ? null : s.reviewedAt() != null ? "REVIEWED" : "DUE " + s.reviewDue(), looks(s.id()))).toList();
    }

    @Override
    @Transactional
    public boolean endFor(UUID tenantId, UUID session, String by) {
        String who = "the company" + (by == null || by.isBlank() ? "" : " (" + by + ")");
        return jdbc.update("UPDATE admin_impersonation_sessions SET state = 'ENDED', ended_at = now(), ended_by = ?, code_hash = NULL WHERE id = ? AND tenant_id = ? AND state = 'OPEN' AND expires_at > now()", who.substring(0, Math.min(255, who.length())), session, tenantId) > 0;
    }

    private static Session session(ResultSet rs) throws SQLException {
        return new Session(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("state"), rs.getObject("tenant_id", UUID.class), rs.getString("company"), rs.getString("tenant_slug"), rs.getObject("admin_user_id", UUID.class),
                rs.getString("admin_email"), rs.getString("ticket"), rs.getString("reason"), texts(rs.getArray("modules")), texts(rs.getArray("shows")), rs.getInt("minutes"), at(rs.getTimestamp("asked_at")), at(rs.getTimestamp("started_at")),
                at(rs.getTimestamp("expires_at")), at(rs.getTimestamp("ended_at")), rs.getString("ended_by"), rs.getString("approved_email"), rs.getString("refused_reason"), at(rs.getTimestamp("told_at")), rs.getInt("told_to"),
                rs.getString("tell_problem"), rs.getObject("review_due", LocalDate.class), rs.getString("reviewed_email"), at(rs.getTimestamp("reviewed_at")), rs.getString("review_notes"), rs.getBoolean("is_open"));
    }

    // ── Telling the owners, and what is overdue ─────────────────────────────────────────────────────────────────────

    /** Every minute. A message that could not be sent is tried again for two days; after that staff are told to phone. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void tellOwners() { SchedulerLease.run(lease, "admin.SupportSessions.tellOwners", Duration.ofMinutes(10), this::tellOwnersNow); }

    void tellOwnersNow() {
        closeOverdue();
        for (UUID id : jdbc.queryForList("SELECT id FROM admin_impersonation_sessions WHERE told_at IS NULL AND state IN ('OPEN', 'ENDED') AND started_at > now() - interval '2 days' ORDER BY asked_at LIMIT 100", UUID.class)) {
            Session s = one(id);
            int sent = 0;
            String problem = null;
            for (String to : owners(s.tenantId())) {
                try { email.sendNow(to, subject(s), message(s), null, null); sent++; }
                catch (Exception e) { problem = e.getClass().getSimpleName(); log.warn("[Support] the owner could not be told about session {}: {}", id, e.getMessage()); }
            }
            if (sent > 0) jdbc.update("UPDATE admin_impersonation_sessions SET told_at = now(), told_to = ?, tell_problem = NULL WHERE id = ?", sent, id);
            else {
                String why = problem == null ? "The company has no address to write to" : "The mail server did not take the message (" + problem + ")";
                boolean first = s.tellProblem() == null;
                jdbc.update("UPDATE admin_impersonation_sessions SET tell_problem = ? WHERE id = ?", why, id);
                if (first) staff.tell("SUPPORT_SESSION", "The owner of " + s.tenantName() + " could not be told about a support session", why + ". It is tried again each minute. If it stays, phone the customer.", s.tenantId());
            }
        }
    }

    /** Each morning: emergency access that nobody has reviewed. */
    @Scheduled(cron = "0 20 7 * * *", zone = "Africa/Johannesburg")
    public void remindReviews() { SchedulerLease.run(lease, "admin.SupportSessions.remindReviews", Duration.ofMinutes(10), this::remindReviewsNow); }

    void remindReviewsNow() {
        for (Session s : jdbc.query(ROW + " WHERE s.kind = 'EMERGENCY' AND s.approved_at IS NOT NULL AND s.reviewed_at IS NULL AND s.review_due <= current_date + 1", (rs, i) -> session(rs)))
            staff.tell("EMERGENCY_ACCESS", "Review the emergency access to " + s.tenantName(), "Due " + s.reviewDue() + ". Someone other than " + s.staffEmail() + " must do it.", s.tenantId());
    }

    /** The clock ends a session by itself; this only writes it down. */
    private void closeOverdue() {
        jdbc.update("UPDATE admin_impersonation_sessions SET state = 'ENDED', ended_at = expires_at, ended_by = 'time' WHERE state = 'OPEN' AND expires_at <= now()");
        jdbc.update("UPDATE admin_impersonation_sessions SET state = 'REFUSED', refused_reason = 'Nobody agreed within an hour' WHERE state = 'ASKED' AND asked_at < now() - make_interval(secs => ?)", (double) ASK_LIVES.toSeconds());
    }

    List<String> owners(UUID tenant) {
        List<String> o = jdbc.queryForList("""
                SELECT DISTINCT u.email FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN roles r ON r.id = ur.role_id AND r.system_key = 'OWNER'
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND u.email IS NOT NULL ORDER BY 1""", String.class, tenant);
        return !o.isEmpty() ? o : jdbc.queryForList("SELECT email FROM tenants WHERE id = ? AND email IS NOT NULL", String.class, tenant);
    }

    private static String subject(Session s) { return "EMERGENCY".equals(s.kind()) ? "HandyFlow used emergency access to your account" : "HandyFlow support opened your account"; }

    private String message(Session s) {
        String zone = BusinessTime.format(BusinessTime.DEFAULT_ZONE, s.startedAt());
        String why = "EMERGENCY".equals(s.kind())
                ? "<p>Two HandyFlow staff agreed to look at your account because of a live incident. Nobody asked you first, so we are telling you now.</p>"
                : "<p>A HandyFlow support person is looking at your account to help with ticket " + HtmlUtils.htmlEscape(s.ticket()) + ".</p>";
        return EmailTemplates.internalMessage(subject(s), why
                + "<p><b>Who:</b> " + HtmlUtils.htmlEscape(s.staffEmail()) + (s.approvedEmail() == null ? "" : ", agreed by " + HtmlUtils.htmlEscape(s.approvedEmail())) + "<br><b>When:</b> " + zone + ", for at most " + s.minutes() + " minutes"
                + "<br><b>Why:</b> " + HtmlUtils.htmlEscape(s.reason()) + "<br><b>Parts of HandyFlow:</b> " + HtmlUtils.htmlEscape(String.join(", ", s.modules())) + "</p>"
                + "<p>They can look and not change anything. " + (s.shows().isEmpty() ? "Health records, pay and identity numbers stay hidden unless you allow them." : "This time these were visible: " + String.join(", ", s.shows()).toLowerCase() + ".")
                + " You can see every page they opened under Privacy and data.</p>", "See what was opened", FrontendLinks.to(webApp, "/settings/privacy"));
    }

    // ── Small things ────────────────────────────────────────────────────────────────────────────────────────────────

    private UUID insert(Staff me, Map<String, Object> t, String kind, String state, String ticket, String reason, List<String> modules, List<String> shows, int minutes, String ip) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO admin_impersonation_sessions (id, admin_user_id, tenant_id, admin_email, admin_name, tenant_slug, reason, started_at, ip_address, kind, state, ticket, modules, shows, minutes, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now(), ?, ?, ?, ?, string_to_array(?, ','), string_to_array(?, ','), ?, CASE WHEN ? = 'OPEN' THEN now() + make_interval(mins => ?) END)""",
                id, me.id(), t.get("id"), me.email(), me.name(), t.get("slug"), reason, ip == null ? null : ip.substring(0, Math.min(45, ip.length())), kind, state, ticket, String.join(",", modules), String.join(",", shows), minutes, state, minutes);
        return id;
    }

    private Map<String, Object> company(String slug) {
        return jdbc.queryForList("SELECT id, name, slug FROM tenants WHERE slug = ?", slug == null ? "" : slug.trim()).stream().findFirst().orElseThrow(() -> refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Company not found"));
    }

    private List<String> modules(List<String> asked) {
        Set<String> all = new TreeSet<>(modulePaths.modules());
        all.add(SupportRules.CORE);
        Set<String> chosen = asked == null ? Set.of() : new TreeSet<>(asked);
        if (chosen.isEmpty()) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose the parts of HandyFlow that the ticket is about.");
        for (String m : chosen) if (!all.contains(m)) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Unknown part: " + m);
        return List.copyOf(chosen);
    }

    /** For the form. */
    public List<String> allModules() { Set<String> all = new TreeSet<>(modulePaths.modules()); all.add(SupportRules.CORE); return List.copyOf(all); }

    private static int minutes(Integer m) {
        int n = m == null ? 30 : m;
        if (n < SupportRules.LEAST_MINUTES || n > SupportRules.MOST_MINUTES) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "A session lasts 5 to 60 minutes.");
        return n;
    }

    private Set<LocalDate> holidays(LocalDate from) { return Set.copyOf(jdbc.queryForList("SELECT DISTINCT holiday_date FROM acc_public_holidays WHERE holiday_date BETWEEN ? AND ?", LocalDate.class, from, from.plusDays(40))); }

    private void audit(Staff me, String action, Map<String, Object> t, Map<String, Object> details) { staff.audit(me.id(), me.email(), action, "TENANT", t.get("id").toString(), (String) t.get("name"), details); }

    private static String text(String s, int least, int most, String problem, String code) {
        String v = s == null ? "" : s.strip();
        if (v.length() < least || v.length() > most) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, code, problem);
        return v;
    }

    private static List<String> texts(Array a) throws SQLException { return a == null ? List.of() : List.of((String[]) a.getArray()); }

    private static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
