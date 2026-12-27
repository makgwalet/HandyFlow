package za.co.handyflow.platform.identity.people;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.application.SubscriptionQueryFacade;
import za.co.handyflow.platform.identity.application.internal.DisposableEmailChecker;
import za.co.handyflow.platform.identity.verified.VerifiedEmail;
import za.co.handyflow.platform.identity.verified.VerifiedEmailPaths;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Inviting many people from a file. The file is checked first and nobody is invited by that; the person then starts it, and {@link PeopleImportWorker}
 * sends the invitations in the background. Lines with an error are left out; the others can go ahead.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PeopleImports {

    static final String METRIC = "IMPORT_ROWS";
    /** For a company without a plan yet, as during a trial. */
    static final String TRIAL_TIER = "STARTER";
    private static final int ROLE = 100;

    public record Problem(int line, String email, String problem) {}

    /** @param seatsLeft how many more people the plan has room for; null: no limit. Fewer than ready means that the import cannot start */
    public record Job(UUID id, String fileName, String status, String note, int rows, int ready, int errors, int invited, int failed, Integer seatsLeft, Instant createdAt, Instant finishedAt, List<Problem> problems) {}

    private record Role(UUID id, String name, Set<String> rights) {}

    private final JdbcTemplate jdbc;
    private final SubscriptionQueryFacade subscriptions;
    private final EntitlementSource entitlements;
    private final DisposableEmailChecker disposable;
    private final VerifiedEmail verified;

    @Transactional
    public Job check(UUID tenantId, UUID userId, Set<String> rights, String fileName, byte[] file) {
        List<PeopleCsv.Row> rows;
        try { rows = PeopleCsv.read(file); }
        catch (PeopleCsv.Unreadable e) { throw new HandyFlowException(e.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"); }
        int most = mostRows(tenantId);
        if (rows.size() > most) throw new HandyFlowException("The file has " + rows.size() + " people. Your plan allows " + most + " in one file. Split the file, or change your plan.", HttpStatus.CONFLICT, "LIMIT_REACHED");

        Set<String> users = new HashSet<>(jdbc.queryForList("SELECT lower(email) FROM users WHERE tenant_id = ?", String.class, tenantId));
        Set<String> invited = new HashSet<>(jdbc.queryForList("SELECT lower(email) FROM user_invitations WHERE tenant_id = ? AND status = 'PENDING' AND expires_at > ?", String.class, tenantId, Timestamp.from(Instant.now())));
        Map<String, Role> roles = roles(tenantId);
        Map<String, Integer> seen = new HashMap<>();

        UUID job = UUID.randomUUID();
        jdbc.update("INSERT INTO people_import_jobs (id, tenant_id, created_by, file_name, status) VALUES (?, ?, ?, ?, 'CHECKED')", job, tenantId, userId, cut(fileName == null || fileName.isBlank() ? "people.csv" : fileName, 255));
        for (PeopleCsv.Row r : rows) {
            List<String> wrong = new ArrayList<>();
            if (r.email().isEmpty()) wrong.add("The email address is missing.");
            else if (r.email().equals(PeopleCsv.EXAMPLE)) wrong.add("This is the example line of the template.");
            else if (!r.email().matches("[^@\\s,;<>]+@[^@\\s,;<>]+\\.[^@\\s.,;<>]{2,}") || r.email().length() > 255) wrong.add("This is not an email address.");
            else {
                Integer first = seen.putIfAbsent(r.email(), r.line());
                if (first != null) wrong.add("The same address is on line " + first + ".");
                else if (users.contains(r.email())) wrong.add("This person already works in HandyFlow for your company.");
                else if (invited.contains(r.email())) wrong.add("This person was already invited.");
                else if (disposable.isDisposable(r.email())) wrong.add("This is a temporary email address.");
            }
            if (r.firstName().isEmpty()) wrong.add("The first name is missing.");
            if (r.lastName().isEmpty()) wrong.add("The last name is missing.");
            for (String s : List.of(r.firstName(), r.lastName(), r.jobTitle(), r.department())) if (s.length() > 100) { wrong.add("A name, job title or department is longer than 100 characters."); break; }
            Role role = r.role().isEmpty() ? null : roles.get(key(r.role()));
            if (!r.role().isEmpty() && role == null) wrong.add("There is no role called \"" + cut(r.role(), 60) + "\".");
            if (role != null && !rights.containsAll(role.rights())) wrong.add("The role " + role.name() + " has access that you do not have yourself.");
            jdbc.update("INSERT INTO people_import_rows (job_id, row_no, email, first_name, last_name, job_title, department, role_name, role_id, status, problem) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    job, r.line(), cut(r.email(), 255), cut(r.firstName(), 100), cut(r.lastName(), 100), cut(r.jobTitle(), 100), cut(r.department(), 100), cut(r.role(), ROLE), role == null ? null : role.id(),
                    wrong.isEmpty() ? "READY" : "ERROR", wrong.isEmpty() ? null : cut(String.join(" ", wrong), 500));
        }
        return get(tenantId, job);
    }

    /** Puts a checked file in the queue, or one that stopped halfway. Whoever starts it is the one who invites. */
    @Transactional
    public Job start(UUID tenantId, UUID userId, UUID jobId) {
        verified.require(tenantId, userId, VerifiedEmailPaths.Action.INVITE);
        Job job = get(tenantId, jobId);
        if (job.ready() == 0) throw new HandyFlowException("There is nobody left to invite in this file.", HttpStatus.CONFLICT, "NOTHING_TO_DO");
        if (job.seatsLeft() != null && job.seatsLeft() < job.ready())
            throw new HandyFlowException("Your plan has room for " + job.seatsLeft() + " more people and the file has " + job.ready() + ". Change your plan, or take people out of the file.", HttpStatus.CONFLICT, "LIMIT_REACHED");
        if (jdbc.update("UPDATE people_import_jobs SET status = 'QUEUED', note = NULL, created_by = ?, started_at = now(), finished_at = NULL WHERE id = ? AND tenant_id = ? AND status IN ('CHECKED', 'STOPPED')", userId, jobId, tenantId) == 0)
            throw new HandyFlowException("This import was started already.", HttpStatus.CONFLICT, "ALREADY_STARTED");
        return get(tenantId, jobId);
    }

    @Transactional(readOnly = true)
    public Job get(UUID tenantId, UUID jobId) {
        return jobs(tenantId, " AND j.id = ?", jobId).stream().findFirst().map(j -> with(j, problems(jobId))).orElseThrow(() -> new HandyFlowException("Import not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    /** The last twenty, without their problems. */
    @Transactional(readOnly = true)
    public List<Job> recent(UUID tenantId) { return jobs(tenantId, ""); }

    @Transactional(readOnly = true)
    public String problemsCsv(UUID tenantId, UUID jobId) {
        get(tenantId, jobId);   // 404 for another company
        StringBuilder out = new StringBuilder("\uFEFF").append(PeopleCsv.line("line", "problem", "email", "first_name", "last_name", "job_title", "department", "role"));
        jdbc.query("SELECT row_no, problem, email, first_name, last_name, job_title, department, role_name FROM people_import_rows WHERE job_id = ? AND status IN ('ERROR', 'FAILED') ORDER BY row_no",
                (rs, i) -> out.append(PeopleCsv.line(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8))).length(), jobId);
        return out.toString();
    }

    /** Rows one file may have on the company's plan. Read from the price book each time. */
    @Transactional(readOnly = true)
    public int mostRows(UUID tenantId) {
        EntitlementSnapshot plan = entitlements.of(TenantId.of(tenantId));
        EntitlementSnapshot.Limit own = plan.limits().get(METRIC);
        if (own != null) return own.value();
        return jdbc.queryForList("SELECT limit_value FROM usage_limits WHERE tier = ? AND metric = ? AND effective_from <= CURRENT_DATE ORDER BY version DESC LIMIT 1", Integer.class, TRIAL_TIER, METRIC).stream().findFirst().orElse(0);
    }

    /** The same count as when one person is invited: active people and invitations that still wait. */
    private Integer seatsLeft(UUID tenantId) {
        int most = subscriptions.getMaxUsers(TenantId.of(tenantId));
        if (most < 0) return null;
        Integer taken = jdbc.queryForObject("SELECT ((SELECT count(*) FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND member_type <> 'WORKER') + (SELECT count(*) FROM user_invitations WHERE tenant_id = ? AND status = 'PENDING' AND expires_at > ?))::int",
                Integer.class, tenantId, tenantId, Timestamp.from(Instant.now()));
        return Math.max(0, most - (taken == null ? 0 : taken));
    }

    private List<Job> jobs(UUID tenantId, String more, Object... args) {
        Integer seats = seatsLeft(tenantId);
        List<Object> all = new ArrayList<>(List.of(tenantId));
        all.addAll(List.of(args));
        return jdbc.query("""
                SELECT j.id, j.file_name, j.status, j.note, j.created_at, j.finished_at, count(*) AS total, count(*) FILTER (WHERE r.status = 'READY') AS ready, count(*) FILTER (WHERE r.status = 'ERROR') AS errors,
                       count(*) FILTER (WHERE r.status = 'INVITED') AS invited, count(*) FILTER (WHERE r.status = 'FAILED') AS failed
                  FROM people_import_jobs j JOIN people_import_rows r ON r.job_id = j.id WHERE j.tenant_id = ?%s GROUP BY j.id ORDER BY j.created_at DESC LIMIT 20
                """.formatted(more), (rs, i) -> new Job(rs.getObject("id", UUID.class), rs.getString("file_name"), rs.getString("status"), rs.getString("note"), rs.getInt("total"), rs.getInt("ready"), rs.getInt("errors"),
                rs.getInt("invited"), rs.getInt("failed"), seats, rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant(), List.of()), all.toArray());
    }

    private List<Problem> problems(UUID jobId) {
        return jdbc.query("SELECT row_no, email, problem FROM people_import_rows WHERE job_id = ? AND status IN ('ERROR', 'FAILED') ORDER BY row_no LIMIT 200", (rs, i) -> new Problem(rs.getInt(1), rs.getString(2), rs.getString(3)), jobId);
    }

    private static Job with(Job j, List<Problem> problems) {
        return new Job(j.id(), j.fileName(), j.status(), j.note(), j.rows(), j.ready(), j.errors(), j.invited(), j.failed(), j.seatsLeft(), j.createdAt(), j.finishedAt(), problems);
    }

    private Map<String, Role> roles(UUID tenantId) {
        Map<String, Role> out = new HashMap<>();
        jdbc.query("SELECT r.id, r.name, p.name FROM roles r LEFT JOIN role_permissions rp ON rp.role_id = r.id LEFT JOIN permissions p ON p.id = rp.permission_id WHERE r.tenant_id = ?", (rs, i) -> {
            Role role = out.get(key(rs.getString(2)));
            if (role == null) out.put(key(rs.getString(2)), role = new Role(rs.getObject(1, UUID.class), rs.getString(2), new TreeSet<>()));
            return rs.getString(3) != null && role.rights().add(rs.getString(3));
        }, tenantId);
        return out;
    }

    private static String key(String role) { return role.toUpperCase(Locale.ROOT).replaceAll("[\\s_-]+", " ").trim(); }

    static String cut(String s, int most) { return s == null ? null : s.length() > most ? s.substring(0, most) : s; }
}
