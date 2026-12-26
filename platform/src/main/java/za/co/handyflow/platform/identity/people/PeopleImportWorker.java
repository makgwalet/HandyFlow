package za.co.handyflow.platform.identity.people;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.identity.dto.request.InviteUserRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Sends the invitations of the imports that were started, a few at a time so that the mail server keeps up. Each person is invited exactly as if the starter
 * had done it by hand: with the rights the starter has at that moment, and with every rule of {@link UserManagementService#inviteUser}. Each line is one
 * transaction with its result, so a restart goes on where it stopped and invites nobody twice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PeopleImportWorker {

    static final String LEASE = "identity-people-import";
    /** Every ten seconds: about 150 a minute. */
    static final int AT_ONCE = 25;

    private record Job(UUID id, UUID tenantId, UUID by, String name) {}
    private record Line(int no, String email, String firstName, String lastName, String jobTitle, String department, UUID roleId) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SchedulerLease lease;
    private final UserManagementService users;

    @Scheduled(fixedDelay = 10_000, initialDelay = 30_000)
    public void scheduled() {
        // Without a look first the lease would be written every ten seconds for nothing.
        if (waiting()) lease.runExclusively(LEASE, Duration.ofMinutes(5), this::run);
    }

    private boolean waiting() { return !jdbc.queryForList("SELECT 1 FROM people_import_jobs WHERE status IN ('QUEUED', 'RUNNING') LIMIT 1", Integer.class).isEmpty(); }

    /** One round: some lines of the oldest import, then the next, so that a large file of one company does not hold up the others. */
    void run() {
        for (Job job : jdbc.query("SELECT j.id, j.tenant_id, j.created_by, trim(u.first_name || ' ' || u.last_name) FROM people_import_jobs j JOIN users u ON u.id = j.created_by WHERE j.status IN ('QUEUED', 'RUNNING') ORDER BY j.started_at LIMIT 10",
                (rs, i) -> new Job(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4)))) {
            try { some(job); }
            catch (RuntimeException e) { log.error("People import {} could not go on: {}", job.id(), e.getMessage()); }
        }
    }

    private void some(Job job) {
        Set<String> rights = rightsNow(job);
        if (!rights.contains("USER_INVITE")) { stop(job, "The person who started this may no longer invite people."); return; }
        jdbc.update("UPDATE people_import_jobs SET status = 'RUNNING' WHERE id = ? AND status = 'QUEUED'", job.id());
        List<Line> lines = jdbc.query("SELECT row_no, email, first_name, last_name, job_title, department, role_id FROM people_import_rows WHERE job_id = ? AND status = 'READY' ORDER BY row_no LIMIT ?",
                (rs, i) -> new Line(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), blankToNull(rs.getString(5)), blankToNull(rs.getString(6)), rs.getObject(7, UUID.class)), job.id(), AT_ONCE);
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(job.by().toString(), null, rights.stream().map(SimpleGrantedAuthority::new).toList()));
            TenantContext.setTenantId(job.tenantId().toString());
            TenantContext.setUserId(job.by().toString());
            TenantContext.setUserName(job.name());
            for (Line l : lines) if (!invite(job, l)) return;
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
        if (jdbc.queryForList("SELECT 1 FROM people_import_rows WHERE job_id = ? AND status = 'READY' LIMIT 1", Integer.class, job.id()).isEmpty()) {
            jdbc.update("UPDATE people_import_jobs SET status = 'DONE', finished_at = now() WHERE id = ?", job.id());
            log.info("People import {} is done tenant={}", job.id(), job.tenantId());
        }
    }

    /** @return false when the rest has to wait too */
    private boolean invite(Job job, Line l) {
        try {
            tx.executeWithoutResult(s -> {
                users.inviteUser(TenantId.of(job.tenantId()), job.by(), new InviteUserRequest(l.email(), l.firstName(), l.lastName(), l.jobTitle(), l.department(), l.roleId()));
                jdbc.update("UPDATE people_import_rows SET status = 'INVITED' WHERE job_id = ? AND row_no = ?", job.id(), l.no());
            });
            return true;
        } catch (HandyFlowException | IllegalArgumentException e) {
            if (e instanceof HandyFlowException h && "USER_LIMIT_EXCEEDED".equals(h.getErrorCode())) { stop(job, "Your plan has no room for more people. Change your plan and start again; nobody is invited twice."); return false; }
            jdbc.update("UPDATE people_import_rows SET status = 'FAILED', problem = ? WHERE job_id = ? AND row_no = ?", PeopleImports.cut(e.getMessage(), 500), job.id(), l.no());
            return true;
        } catch (RuntimeException e) {
            log.error("People import {} line {} failed: {}", job.id(), l.no(), e.getMessage());
            jdbc.update("UPDATE people_import_rows SET status = 'FAILED', problem = 'Something went wrong on our side. Invite this person by hand.' WHERE job_id = ? AND row_no = ?", job.id(), l.no());
            return true;
        }
    }

    private void stop(Job job, String note) { jdbc.update("UPDATE people_import_jobs SET status = 'STOPPED', note = ?, finished_at = now() WHERE id = ?", note, job.id()); }

    /** Read again each round: rights that were taken away stop the import. */
    private Set<String> rightsNow(Job job) {
        return Set.copyOf(jdbc.queryForList("SELECT DISTINCT p.name FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id"
                + " JOIN tenants t ON t.id = u.tenant_id WHERE u.id = ? AND u.tenant_id = ? AND u.status = 'ACTIVE' AND t.status IN ('TRIAL', 'ACTIVE')", String.class, job.by(), job.tenantId()));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
