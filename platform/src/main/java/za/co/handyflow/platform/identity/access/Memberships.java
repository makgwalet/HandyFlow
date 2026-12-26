package za.co.handyflow.platform.identity.access;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.identity.MembershipFacade;
import za.co.handyflow.platform.identity.application.internal.AccessAuditService;
import za.co.handyflow.platform.identity.application.internal.GrantCeiling;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenSecuritySweep;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.MembershipVersions;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The end of a membership. The person cannot sign in to this company any more, every role is closed and every session ends. Their record, their history and their other
 * companies stay. Unlike a suspension, coming back gives no old access by itself: roles are given again.
 * <p>
 * An end in the future is written as a date. {@link MembershipVersions} and the sign-in look at the date, so access stops on time also when the job below is late; the
 * job only tidies up.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Memberships implements MembershipFacade {

    static final String LEASE = "identity-membership-ends";

    private record Row(UUID tenantId, UUID id, String email, String status, Instant endsAt) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SchedulerLease lease;
    private final RoleAssignments roles;
    private final AccessAuditService audit;
    private final RefreshTokenSecuritySweep sessions;
    private final MembershipVersions versions;
    private final Clock clock;

    /** @param at null: now */
    @Transactional
    public void end(TenantId tenant, UUID by, UUID person, Instant at, String why) {
        String reason = RoleAssignments.reason(why);
        Row r = row(tenant, person);
        if (person.equals(by)) throw RoleAssignments.refuse(HttpStatus.FORBIDDEN, GrantCeiling.CODE, "You cannot end your own access.");
        if (!"ACTIVE".equals(r.status())) throw RoleAssignments.refuse(HttpStatus.CONFLICT, "NOT_ACTIVE", "This person has no access already.");
        roles.requireOwnerFor(tenant, by, person, null);
        GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(), jdbc.queryForList("SELECT DISTINCT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, person),
                "end the access of someone who has more than you");
        roles.requireAnotherOwner(tenant, person);
        set(r, at, by, reason);
    }

    @Override
    @Transactional
    public Outcome employmentEnds(TenantId tenant, UUID person, LocalDate lastDay, UUID by) {
        Row r = find(tenant, person);
        if (r == null || !"ACTIVE".equals(r.status())) return Outcome.NOT_A_MEMBER;
        if (roles.isOnlyOwner(tenant, person)) {
            audit.record(tenant, "MEMBERSHIP_KEPT_ONLY_OWNER", "USER", person, r.email(), null, Map.of("reason", "Employment ended, but this is the only Owner"));
            log.warn("Employment ended for the only Owner of tenant={}: the membership stays until there is another Owner", tenant.getValue());
            return Outcome.ONLY_OWNER;
        }
        return set(r, lastDay.plusDays(1).atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant(), by, "Employment ended, last day " + lastDay) ? Outcome.ENDED : Outcome.WILL_END;
    }

    private boolean set(Row r, Instant at, UUID by, String reason) {
        Instant now = clock.instant();
        if (at != null && at.isAfter(now)) {
            jdbc.update("UPDATE users SET ends_at = ?, ended_reason = ? WHERE id = ?", Timestamp.from(at), reason, r.id());
            versions.forget(r.id());
            audit.record(TenantId.of(r.tenantId()), "MEMBERSHIP_WILL_END", "USER", r.id(), r.email(), null, Map.of("at", at.toString(), "reason", reason));
            return false;
        }
        close(r, now, by, reason);
        return true;
    }

    private void close(Row r, Instant at, UUID by, String reason) {
        jdbc.update("UPDATE users SET status = 'INACTIVE', ends_at = ?, ended_reason = ?, version = version + 1 WHERE id = ?", Timestamp.from(at), reason, r.id());
        jdbc.update("UPDATE role_assignments SET revoked_at = now(), revoked_by = ?, revoke_reason = ? WHERE membership_id = ? AND revoked_at IS NULL", by, reason, r.id());
        versions.forget(r.id());
        audit.record(TenantId.of(r.tenantId()), "MEMBERSHIP_ENDED", "USER", r.id(), r.email(), null, Map.of("reason", reason));
        int n = sessions.revokeAllActiveSessionsForUser(r.id());
        log.info("Membership ended: user={} tenant={} sessions={}", r.id(), r.tenantId(), n);
    }

    /** Coming back, or an end that was called off. Roles that were closed stay closed. */
    @Transactional
    public void reopen(UUID person) {
        jdbc.update("UPDATE users SET ends_at = NULL, ended_reason = NULL WHERE id = ? AND ends_at IS NOT NULL", person);
        versions.forget(person);
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void scheduled() {
        if (!due().isEmpty()) lease.runExclusively(LEASE, Duration.ofMinutes(5), this::run);
    }

    void run() {
        for (Row r : due()) {
            try {
                tx.executeWithoutResult(s -> {
                    if (roles.isOnlyOwner(TenantId.of(r.tenantId()), r.id())) return;   // cannot be: an only Owner gets no end
                    close(r, r.endsAt(), null, jdbc.queryForObject("SELECT COALESCE(ended_reason, 'Reached its end date') FROM users WHERE id = ?", String.class, r.id()));
                });
            } catch (RuntimeException e) { log.error("Membership {} could not be ended: {}", r.id(), e.getMessage()); }
        }
    }

    private List<Row> due() { return jdbc.query(ROW + " WHERE ends_at <= now() AND status = 'ACTIVE' ORDER BY ends_at LIMIT 200", (rs, i) -> read(rs)); }

    private static final String ROW = "SELECT tenant_id, id, email, status, ends_at FROM users";

    private static Row read(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp e = rs.getTimestamp(5);
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), e == null ? null : e.toInstant());
    }

    private Row find(TenantId tenant, UUID person) {
        return person == null ? null : jdbc.query(ROW + " WHERE id = ? AND tenant_id = ?", (rs, i) -> read(rs), person, tenant.getValue()).stream().findFirst().orElse(null);
    }

    private Row row(TenantId tenant, UUID person) {
        Row r = find(tenant, person);
        if (r == null) throw RoleAssignments.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Person not found");
        return r;
    }
}
