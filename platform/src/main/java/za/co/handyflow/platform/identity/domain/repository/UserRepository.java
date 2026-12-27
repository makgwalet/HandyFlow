package za.co.handyflow.platform.identity.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    // ── Login queries ─────────────────────────────────────────────────────────

    // WHY include tenantId in every query?
    // Multi-tenancy enforcement at the DB layer.
    // Even if someone passes the wrong userId, they can't get
    // another tenant's user because tenantId won't match.
    Optional<User> findByEmailAndTenantId(String email, TenantId tenantId);

    boolean existsByEmailAndTenantId(String email, TenantId tenantId);

    // WHY this query? Login only needs email — we don't know tenantId yet.
    // We find by email alone, then validate the tenant separately.
    @Query("SELECT u FROM User u WHERE u.email = :email")
    Optional<User> findByEmailAcrossTenants(String email);

    /** Everyone with this address, over all companies: only for signing in and resetting a password, before a company is known. Oldest first. */
    @Query("SELECT u FROM User u WHERE u.email = :email ORDER BY u.createdAt")
    List<User> findSignInsByEmail(String email);

    // ── User management queries ───────────────────────────────────────────────

    /** People with a sign-in of the web, sorted alphabetically. Field workers have a list of their own (workers module). */
    @Query("SELECT DISTINCT u FROM User u LEFT JOIN FETCH u.roles WHERE u.tenantId = :tenantId AND u.memberType <> 'WORKER' ORDER BY u.lastName, u.firstName")
    List<User> findByTenantIdOrderByLastNameAscFirstNameAsc(TenantId tenantId);

    /** Get a specific user, scoped to the tenant — prevents cross-tenant access. */
    Optional<User> findByIdAndTenantId(UUID id, TenantId tenantId);

    /** Check if email is already taken in this tenant — used before sending invitation. */
    boolean existsByTenantIdAndEmail(TenantId tenantId, String email);

    /** How many people have each role: rows of [role id, count]. A role that nobody has is not in it. */
    @Query("SELECT r.id, COUNT(u) FROM User u JOIN u.roles r WHERE u.tenantId = :tenantId GROUP BY r.id")
    List<Object[]> countByRole(TenantId tenantId);

    /** Count users assigned to a specific role name in this tenant — used for role display. */
    @Query("""
        SELECT COUNT(u) FROM User u
        JOIN u.roles r
        WHERE u.tenantId = :tenantId
        AND r.name = :roleName
        """)
    int countByTenantIdAndRoleName(TenantId tenantId, String roleName);

    /**
     * NEW (identity module modernization): same shape as
     * countByTenantIdAndRoleName above, but also filters on status —
     * needed to answer "is this the tenant's last remaining ADMIN"
     * correctly. countByTenantIdAndRoleName alone counts every user
     * with that role regardless of ACTIVE/INACTIVE, so it can't
     * distinguish "one active admin plus three deactivated ones" from
     * "four active admins" — exactly the distinction
     * UserManagementService's new last-admin guard needs.
     */
    @Query("""
        SELECT COUNT(u) FROM User u
        JOIN u.roles r
        WHERE u.tenantId = :tenantId
        AND r.name = :roleName
        AND u.status = :status
        """)
    int countByTenantIdAndRoleNameAndStatus(TenantId tenantId, String roleName,
                                             User.UserStatus status);
}
