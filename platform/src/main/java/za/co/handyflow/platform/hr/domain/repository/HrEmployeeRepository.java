package za.co.handyflow.platform.hr.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HrEmployeeRepository extends JpaRepository<HrEmployee, UUID> {

    @Query("""
    SELECT e FROM HrEmployee e
    WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL
    AND (:status IS NULL OR e.status = :status)
    AND (CAST(:search AS string) IS NULL
         OR LOWER(e.firstName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR LOWER(e.lastName)  LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR LOWER(CONCAT(e.firstName, ' ', e.lastName)) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR e.employeeNumber   LIKE CONCAT('%', CAST(:search AS string), '%'))
    ORDER BY e.lastName, e.firstName
    """)
    Page<HrEmployee> findAllActive(TenantId tenantId, String status,
                                   String search, Pageable pageable);

    /**
     * As {@link #findAllActive}, only people whose work permit or passport ends on or before the date (including those already past).
     * Someone who has left is left out unless the status asks for them.
     */
    @Query("""
    SELECT e FROM HrEmployee e
    WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL
    AND (:status IS NULL OR e.status = :status)
    AND (:status IS NOT NULL OR e.status <> 'TERMINATED')
    AND ((e.workPermitExpiry IS NOT NULL AND e.workPermitExpiry <= :limit) OR (e.passportExpiry IS NOT NULL AND e.passportExpiry <= :limit))
    AND (CAST(:search AS string) IS NULL
         OR LOWER(e.firstName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR LOWER(e.lastName)  LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR LOWER(CONCAT(e.firstName, ' ', e.lastName)) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR e.employeeNumber   LIKE CONCAT('%', CAST(:search AS string), '%'))
    ORDER BY e.lastName, e.firstName
    """)
    Page<HrEmployee> findAllActiveExpiring(TenantId tenantId, String status, String search, java.time.LocalDate limit, Pageable pageable);

    @Query("SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.status = 'ACTIVE' AND e.deletedAt IS NULL ORDER BY e.lastName")
    List<HrEmployee> findAllActiveList(TenantId tenantId);

    /**
     * Terminated employees a pay run for a period still has to deal with:
     * <ul>
     *   <li>leaving after the end of the period (terminated on record, still working): paid as normal;</li>
     *   <li>leaving within the period, or recorded late (not before {@code earliest}): their last pay, unless a pay run other than this one
     *       that was not cancelled already covers the days up to the day they left.</li>
     * </ul>
     */
    @Query("""
            SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.status = 'TERMINATED' AND e.deletedAt IS NULL
              AND e.endDate IS NOT NULL AND e.startDate <= :periodEnd
              AND (e.endDate > :periodEnd
                   OR (e.endDate >= :earliest AND NOT EXISTS (
                         SELECT 1 FROM HrPayslip p, HrPayRun r WHERE p.employeeId = e.id AND r.id = p.payRunId
                           AND r.id <> :runId AND r.status <> 'CANCELLED' AND r.periodEnd >= e.endDate)))
            ORDER BY e.lastName""")
    List<HrEmployee> terminatedForPay(TenantId tenantId, java.time.LocalDate periodEnd, java.time.LocalDate earliest, java.util.UUID runId);

    @Query("SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.id = :id AND e.deletedAt IS NULL")
    Optional<HrEmployee> findActiveById(TenantId tenantId, UUID id);

    @Query("SELECT COUNT(e) FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL")
    long countByTenant(TenantId tenantId);

    /** Other live employees with the same ID number. Used to refuse duplicates. */
    @Query("SELECT COUNT(e) FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL AND e.idNumberHash = :idHash AND (:excludeId IS NULL OR e.id <> :excludeId)")
    long countByIdNumberHash(TenantId tenantId, String idHash, UUID excludeId);

    /**
     * How many other live employees have this ID number. The number is stored encrypted, so the match is made on its keyed hash.
     * Employees saved before the hash existed are found once "Encrypt existing records" has been run.
     */
    default long countByIdNumber(TenantId tenantId, String idNumber, UUID excludeId) {
        String hash = za.co.handyflow.platform.hr.domain.model.HrEmployee.idNumberHash(idNumber);
        return hash == null ? 0 : countByIdNumberHash(tenantId, hash, excludeId);
    }

    /** Current employees, in every company, whose work permit or passport ends on or before the date (including those already past). */
    @Query("SELECT e FROM HrEmployee e WHERE e.deletedAt IS NULL AND e.status <> 'TERMINATED' AND ((e.workPermitExpiry IS NOT NULL AND e.workPermitExpiry <= :limit) OR (e.passportExpiry IS NOT NULL AND e.passportExpiry <= :limit))")
    List<HrEmployee> withDocumentsExpiringBy(java.time.LocalDate limit);

    @Query("SELECT COUNT(e) FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL AND e.passportCountry = :country AND e.passportNumber = :number AND (:excludeId IS NULL OR e.id <> :excludeId)")
    long countByPassport(TenantId tenantId, String country, String number, UUID excludeId);

    @Query("SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.userId = :userId AND e.deletedAt IS NULL")
    Optional<HrEmployee> findByUserId(TenantId tenantId, UUID userId);

    /** Whether somebody who has not left reports directly to the employee of this sign-in. */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM hr_employees m JOIN hr_employees e ON e.tenant_id = m.tenant_id AND e.manager_id = m.id
                            WHERE m.tenant_id = :#{#tenantId.value} AND m.user_id = :userId AND m.deleted_at IS NULL
                              AND e.status <> 'TERMINATED' AND e.deleted_at IS NULL)""", nativeQuery = true)
    boolean hasDirectReports(TenantId tenantId, UUID userId);

    /** Who, of those who have not left, reports directly to the employee of this sign-in. */
    @Query("SELECT e.id FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.status <> 'TERMINATED' AND e.deletedAt IS NULL "
            + "AND e.managerId = (SELECT m.id FROM HrEmployee m WHERE m.tenantId = :#{#tenantId.value} AND m.userId = :userId AND m.deletedAt IS NULL)")
    List<UUID> directReportsOf(TenantId tenantId, UUID userId);

    /** The employee of this sign-in and everyone who reports to them, however many levels down. UNION also ends a circle of managers. */
    @Query(value = """
            WITH RECURSIVE team(id) AS (
                SELECT m.id FROM hr_employees m WHERE m.tenant_id = :#{#tenantId.value} AND m.user_id = :userId AND m.deleted_at IS NULL
                UNION
                SELECT e.id FROM hr_employees e JOIN team t ON e.manager_id = t.id
                 WHERE e.tenant_id = :#{#tenantId.value} AND e.status <> 'TERMINATED' AND e.deleted_at IS NULL)
            SELECT id FROM team""", nativeQuery = true)
    List<UUID> teamOf(TenantId tenantId, UUID userId);

    /** As {@link #findAllActive}, only these people and only those who have not left. */
    @Query("""
    SELECT e FROM HrEmployee e
    WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL AND e.status <> 'TERMINATED' AND e.id IN :ids
    AND (:status IS NULL OR e.status = :status)
    AND (CAST(:search AS string) IS NULL
         OR LOWER(CONCAT(e.firstName, ' ', e.lastName)) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
         OR e.employeeNumber   LIKE CONCAT('%', CAST(:search AS string), '%'))
    ORDER BY e.lastName, e.firstName
    """)
    Page<HrEmployee> findTeam(TenantId tenantId, java.util.Collection<UUID> ids, String status, String search, Pageable pageable);

    /** Rows of [id, first name, last name] of those who have not left. */
    @Query("SELECT e.id, e.firstName, e.lastName FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.id IN :ids AND e.status <> 'TERMINATED' AND e.deletedAt IS NULL")
    List<Object[]> findNames(TenantId tenantId, java.util.Collection<UUID> ids);

    /** Everyone not yet terminated, for building the reporting lines. */
    @Query("SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.status <> 'TERMINATED' AND e.deletedAt IS NULL")
    List<HrEmployee> findNotTerminated(TenantId tenantId);

    /** Live employees by id, whatever their status, so a leaver on the last run can still be paid. */
    @Query("SELECT e FROM HrEmployee e WHERE e.tenantId = :#{#tenantId.value} AND e.id IN :ids AND e.deletedAt IS NULL")
    List<HrEmployee> findAllByIds(TenantId tenantId, java.util.Collection<UUID> ids);
}
