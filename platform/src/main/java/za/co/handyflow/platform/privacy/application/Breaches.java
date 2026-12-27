package za.co.handyflow.platform.privacy.application;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.shared.FrontendLinks;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The register of security compromises (POPIA, section 22), with the steps in their order. HandyFlow is mostly the operator, so its first duty is to tell its customers at
 * once; as responsible party for its own accounts it also reports to the Regulator and the people. The register gives no deadlines: it shows how long ago the breach was found.
 */
@Service
@RequiredArgsConstructor
public class Breaches {

    public record New(String title, String whatHappened, Instant foundAt, Instant happenedFrom, String severity, List<String> dataKinds, Integer people, String ourRole, UUID ticketId, String officerEmail) {}

    public record StepDone(String step, Instant doneAt, String note, String reference, boolean notNeeded, String by) {}
    public record Company(UUID id, String name, String slug, String message, Instant toldAt, String toldBy, int toldTo) {}
    /** @param next the step that waits, or null when it can be closed */
    public record Breach(UUID id, int number, String title, String whatHappened, Instant foundAt, Instant happenedFrom, String severity, List<String> dataKinds, Integer people, String ourRole, UUID ticketId, String officerEmail,
                         String state, Instant createdAt, Instant closedAt, List<StepDone> steps, List<Company> companies, String next) {}

    /** What a company sees: only what it was told. */
    public record Notice(int number, String title, String message, Instant toldAt) {}

    static final List<String> STEPS = List.of("CONTAINED", "ASSESSED", "CUSTOMERS_TOLD", "REGULATOR_TOLD", "PEOPLE_TOLD", "LEARNED");
    private static final Set<String> KINDS = Set.of("CONTACT", "IDENTITY", "FINANCIAL", "PAYROLL", "HEALTH", "CHILDREN", "SIGN_IN", "OTHER");

    private final JdbcTemplate jdbc;
    private final People people;
    private final PlatformStaffFacade staff;

    @Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String webApp;

    @Transactional
    public Breach add(UUID by, String email, New n) {
        need(n.title(), 5, 200, "Give it a short title.");
        need(n.whatHappened(), 20, 20_000, "Describe what happened in at least 20 characters.");
        if (n.foundAt() == null || n.foundAt().isAfter(Instant.now().plusSeconds(300))) throw invalid("When was it found? It cannot be in the future.");
        if (!Set.of("LOW", "MEDIUM", "HIGH").contains(String.valueOf(n.severity()))) throw invalid("Choose how serious it is.");
        if (!Set.of("OPERATOR", "RESPONSIBLE", "BOTH").contains(String.valueOf(n.ourRole()))) throw invalid("Choose whose data it is: a customer's, HandyFlow's own, or both.");
        List<String> kinds = n.dataKinds() == null ? List.of() : new TreeSet<>(n.dataKinds()).stream().toList();
        if (!KINDS.containsAll(kinds)) throw invalid("Unknown kind of data.");
        if (n.people() != null && n.people() < 0) throw invalid("The number of people cannot be negative.");
        need(n.officerEmail(), 5, 255, "Who is the officer in charge of this? Give an email address.");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO privacy_breaches (id, title, what_happened, found_at, happened_from, severity, data_kinds, people, our_role, ticket_id, officer_email, created_by) VALUES (?, ?, ?, ?, ?, ?, string_to_array(?, ','), ?, ?, ?, ?, ?)""",
                id, n.title().strip(), n.whatHappened().strip(), Timestamp.from(n.foundAt()), n.happenedFrom() == null ? null : Timestamp.from(n.happenedFrom()), n.severity(), String.join(",", kinds), n.people(), n.ourRole(), n.ticketId(), n.officerEmail().strip(), by);
        staff.audit(by, email, "BREACH_ADDED", "BREACH", id.toString(), n.title(), Map.of("severity", n.severity()));
        staff.tell("BREACH", "A breach was added to the register: " + n.title(), "Severity " + n.severity() + ". In charge: " + n.officerEmail() + ".", null);
        return one(id);
    }

    @Transactional(readOnly = true)
    public List<Breach> all() { return jdbc.query("SELECT * FROM privacy_breaches ORDER BY (state = 'OPEN') DESC, found_at DESC LIMIT 200", (rs, i) -> breach(rs)); }

    @Transactional(readOnly = true)
    public Breach one(UUID id) { return jdbc.query("SELECT * FROM privacy_breaches WHERE id = ?", (rs, i) -> breach(rs), id).stream().findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Breach not found")); }

    /** A step that is not needed still needs a reason. The customers' step is done by telling them, not by ticking it. */
    @Transactional
    public Breach step(UUID by, String email, UUID id, String step, Instant doneAt, String note, String reference, boolean notNeeded) {
        Breach b = open(id);
        if (!STEPS.contains(String.valueOf(step))) throw invalid("Unknown step.");
        need(note, 5, 10_000, notNeeded ? "Say why this step is not needed." : "Write what was done.");
        if (step.equals("CUSTOMERS_TOLD") && !notNeeded && (b.companies().isEmpty() || b.companies().stream().anyMatch(c -> c.toldAt() == null))) throw People.refuse(HttpStatus.CONFLICT, "CUSTOMERS_WAIT", "Add the companies that are affected and tell each of them first.");
        if (step.equals("CUSTOMERS_TOLD") && notNeeded && !b.companies().isEmpty()) throw People.refuse(HttpStatus.CONFLICT, "CUSTOMERS_WAIT", "Companies are affected, so they must be told.");
        if (step.equals("REGULATOR_TOLD") && !notNeeded && (reference == null || reference.isBlank())) throw invalid("Give the reference that the Information Regulator's eServices portal showed.");
        Instant when = doneAt == null ? Instant.now() : doneAt;
        if (when.isAfter(Instant.now().plusSeconds(300))) throw invalid("This cannot be in the future.");
        jdbc.update("""
                INSERT INTO privacy_breach_steps (breach_id, step, done_at, note, reference, not_needed, by_email) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (breach_id, step) DO UPDATE SET done_at = EXCLUDED.done_at, note = EXCLUDED.note, reference = EXCLUDED.reference, not_needed = EXCLUDED.not_needed, by_email = EXCLUDED.by_email, written_at = now()""",
                id, step, Timestamp.from(when), note.strip(), reference == null || reference.isBlank() ? null : reference.strip(), notNeeded, email);
        staff.audit(by, email, "BREACH_STEP", "BREACH", id.toString(), b.title(), Map.of("step", step, "notNeeded", notNeeded, "note", note.strip().substring(0, Math.min(500, note.strip().length()))));
        return one(id);
    }

    @Transactional
    public Breach addCompany(UUID by, String email, UUID id, String slug) {
        Breach b = open(id);
        List<UUID> t = jdbc.queryForList("SELECT id FROM tenants WHERE slug = ?", UUID.class, slug == null ? "" : slug.strip());
        if (t.isEmpty()) throw People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Company not found");
        jdbc.update("INSERT INTO privacy_breach_companies (breach_id, tenant_id) VALUES (?, ?) ON CONFLICT DO NOTHING", id, t.get(0));
        // Somebody more to tell: the step is open again.
        jdbc.update("DELETE FROM privacy_breach_steps WHERE breach_id = ? AND step = 'CUSTOMERS_TOLD' AND EXISTS (SELECT 1 FROM privacy_breach_companies WHERE breach_id = ? AND told_at IS NULL)", id, id);
        staff.audit(by, email, "BREACH_COMPANY_ADDED", "BREACH", id.toString(), b.title(), Map.of("company", slug.strip()));
        return one(id);
    }

    /** Sends the words to the owners and shows them on the company's privacy page. A company that no message reached stays open. */
    @Transactional
    public Breach tellCompany(UUID by, String email, UUID id, UUID tenant, String message) {
        Breach b = open(id);
        need(message, 40, 20_000, "Tell them what happened, which data, what you did and what they should do, in at least 40 characters.");
        Company c = b.companies().stream().filter(x -> x.id().equals(tenant)).findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "This company is not in this breach."));
        int sent = people.tell(tenant, "A security incident that affects your data in HandyFlow", "<p>" + HtmlUtils.htmlEscape(message.strip()).replace("\n", "<br>") + "</p>", "Open Privacy and data", FrontendLinks.to(webApp, "/settings/privacy"));
        if (sent == 0) throw People.refuse(HttpStatus.BAD_GATEWAY, "NOT_SENT", "No message reached an owner of " + c.name() + ". Phone them, then try again.");
        jdbc.update("UPDATE privacy_breach_companies SET message = ?, told_at = COALESCE(told_at, now()), told_by = ?, told_to = ? WHERE breach_id = ? AND tenant_id = ?", message.strip(), email, sent, id, tenant);
        staff.audit(by, email, "BREACH_COMPANY_TOLD", "BREACH", id.toString(), b.title(), Map.of("company", c.slug(), "owners", sent));
        return one(id);
    }

    @Transactional
    public Breach close(UUID by, String email, UUID id) {
        Breach b = open(id);
        if (b.next() != null) throw People.refuse(HttpStatus.CONFLICT, "STEPS_OPEN", "Finish every step, or say why one is not needed. Next: " + b.next().toLowerCase().replace('_', ' '));
        jdbc.update("UPDATE privacy_breaches SET state = 'CLOSED', closed_at = now(), closed_email = ? WHERE id = ?", email, id);
        staff.audit(by, email, "BREACH_CLOSED", "BREACH", id.toString(), b.title(), null);
        return one(id);
    }

    @Transactional(readOnly = true)
    public List<Notice> notices(UUID tenant) {
        return jdbc.query("SELECT b.number, b.title, c.message, c.told_at FROM privacy_breach_companies c JOIN privacy_breaches b ON b.id = c.breach_id WHERE c.tenant_id = ? AND c.told_at IS NOT NULL ORDER BY c.told_at DESC",
                (rs, i) -> new Notice(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), tenant);
    }

    private Breach open(UUID id) {
        Breach b = one(id);
        if (!"OPEN".equals(b.state())) throw People.refuse(HttpStatus.CONFLICT, "BREACH_CLOSED", "This breach is closed.");
        return b;
    }

    private Breach breach(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        Map<String, StepDone> steps = new LinkedHashMap<>();
        jdbc.query("SELECT step, done_at, note, reference, not_needed, by_email FROM privacy_breach_steps WHERE breach_id = ?", r -> { steps.put(r.getString(1), new StepDone(r.getString(1), r.getTimestamp(2).toInstant(), r.getString(3), r.getString(4), r.getBoolean(5), r.getString(6))); }, id);
        List<StepDone> inOrder = new ArrayList<>();
        for (String s : STEPS) if (steps.containsKey(s)) inOrder.add(steps.get(s));
        List<Company> companies = jdbc.query("SELECT t.id, t.name, t.slug, c.message, c.told_at, c.told_by, c.told_to FROM privacy_breach_companies c JOIN tenants t ON t.id = c.tenant_id WHERE c.breach_id = ? ORDER BY t.name",
                (r, i) -> new Company(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), CompanyExports.at(r.getTimestamp(5)), r.getString(6), r.getInt(7)), id);
        return new Breach(id, rs.getInt("number"), rs.getString("title"), rs.getString("what_happened"), rs.getTimestamp("found_at").toInstant(), CompanyExports.at(rs.getTimestamp("happened_from")), rs.getString("severity"),
                List.of((String[]) rs.getArray("data_kinds").getArray()), rs.getObject("people", Integer.class), rs.getString("our_role"), rs.getObject("ticket_id", UUID.class), rs.getString("officer_email"), rs.getString("state"),
                rs.getTimestamp("created_at").toInstant(), CompanyExports.at(rs.getTimestamp("closed_at")), inOrder, companies, STEPS.stream().filter(s -> !steps.containsKey(s)).findFirst().orElse(null));
    }

    private static void need(String s, int least, int most, String problem) { if (s == null || s.strip().length() < least || s.strip().length() > most) throw invalid(problem); }

    private static RuntimeException invalid(String problem) { return People.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", problem); }
}
