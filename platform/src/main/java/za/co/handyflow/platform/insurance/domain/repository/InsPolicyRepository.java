package za.co.handyflow.platform.insurance.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every {@code @Query} below binds {@code tenantId} DIRECTLY
 * ({@code WHERE p.tenantId = :tenantId}) — {@code InsPolicy.tenantId} is
 * {@code @Embedded TenantId}, so this is the confirmed-correct form (see
 * {@code LpMatterRepository}/{@code LitigationMatterRepository}, and the
 * standing bug note in
 * {@code HandyFlow-Bug-EntitlementService-TenantModule-Disconnect.md}
 * against the {@code :#{#tenantId.value}} SpEL-unwrap anti-pattern, which
 * is only correct for entities whose tenant column is a raw {@code UUID}).
 */
public interface InsPolicyRepository extends JpaRepository<InsPolicy, UUID> {

    @Query("SELECT p FROM InsPolicy p WHERE p.tenantId = :tenantId AND p.id = :id")
    Optional<InsPolicy> findActiveById(@Param("tenantId") TenantId tenantId, @Param("id") UUID id);

    @Query("""
        SELECT p FROM InsPolicy p
        WHERE p.tenantId = :tenantId
        AND (:status IS NULL OR p.status = :status)
        AND (:lineOfBusiness IS NULL OR p.lineOfBusiness = :lineOfBusiness)
        AND (:search IS NULL OR LOWER(p.policyNumber) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.insurerName) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.assetReference) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY p.expiryDate ASC
        """)
    Page<InsPolicy> search(@Param("tenantId") TenantId tenantId, @Param("status") String status,
                            @Param("lineOfBusiness") String lineOfBusiness, @Param("search") String search,
                            Pageable pageable);

    /** Same as {@link #search} but only for these types of cover (a user limited to some types of cover). */
    @Query("""
        SELECT p FROM InsPolicy p
        WHERE p.tenantId = :tenantId
        AND p.lineOfBusiness IN :lines
        AND (:status IS NULL OR p.status = :status)
        AND (:lineOfBusiness IS NULL OR p.lineOfBusiness = :lineOfBusiness)
        AND (:search IS NULL OR LOWER(p.policyNumber) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.insurerName) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.assetReference) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY p.expiryDate ASC
        """)
    Page<InsPolicy> searchIn(@Param("tenantId") TenantId tenantId, @Param("status") String status,
                              @Param("lineOfBusiness") String lineOfBusiness, @Param("search") String search,
                              @Param("lines") java.util.Collection<String> lines, Pageable pageable);

    /** Policies that renew this one (normally one; a cancelled successor can leave a second). */
    @Query("SELECT p FROM InsPolicy p WHERE p.tenantId = :tenantId AND p.renewalOfPolicyId = :policyId ORDER BY p.startDate DESC")
    List<InsPolicy> findSuccessors(@Param("tenantId") TenantId tenantId, @Param("policyId") UUID policyId);

    /** Same insurer and number already on file (case-insensitive), ignoring cancelled policies and one excluded id. */
    @Query("""
        SELECT COUNT(p) FROM InsPolicy p
        WHERE p.tenantId = :tenantId AND LOWER(p.insurerName) = LOWER(:insurer) AND LOWER(p.policyNumber) = LOWER(:number)
        AND p.status <> 'CANCELLED' AND p.id <> :excludeId
        """)
    long countDuplicates(@Param("tenantId") TenantId tenantId, @Param("insurer") String insurer,
                         @Param("number") String number, @Param("excludeId") UUID excludeId);

    /** Policies whose cover ended before {@code today} and are still open. Cover runs through its last day, hence strictly before. */
    @Query("""
        SELECT p.id FROM InsPolicy p
        WHERE p.status IN ('ACTIVE', 'LAPSED') AND p.expiryDate < :today
        """)
    List<UUID> findExpiredIds(@Param("today") LocalDate today);

    /** Scheduled policies whose start date has arrived. */
    @Query("SELECT p.id FROM InsPolicy p WHERE p.status = 'SCHEDULED' AND p.startDate <= :today")
    List<UUID> findDueToStartIds(@Param("today") LocalDate today);

    /** Open policies ending within the window that have no (non-cancelled) renewal lined up. The stage is decided in Java. */
    @Query("""
        SELECT p.id FROM InsPolicy p
        WHERE p.status IN ('ACTIVE', 'LAPSED') AND p.expiryDate BETWEEN :today AND :lookahead
        AND NOT EXISTS (SELECT 1 FROM InsPolicy s WHERE s.renewalOfPolicyId = p.id AND s.status <> 'CANCELLED')
        """)
    List<UUID> findReminderCandidateIds(@Param("today") LocalDate today, @Param("lookahead") LocalDate lookahead);

    /** Same as {@link #searchIn} and only these policies (a user limited to some entities). */
    @Query("""
        SELECT p FROM InsPolicy p
        WHERE p.tenantId = :tenantId
        AND p.lineOfBusiness IN :lines
        AND p.id IN :ids
        AND (:status IS NULL OR p.status = :status)
        AND (:lineOfBusiness IS NULL OR p.lineOfBusiness = :lineOfBusiness)
        AND (:search IS NULL OR LOWER(p.policyNumber) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.insurerName) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(p.assetReference) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY p.expiryDate ASC
        """)
    Page<InsPolicy> searchInIds(@Param("tenantId") TenantId tenantId, @Param("status") String status,
                                @Param("lineOfBusiness") String lineOfBusiness, @Param("search") String search,
                                @Param("lines") java.util.Collection<String> lines, @Param("ids") java.util.Collection<UUID> ids, Pageable pageable);
}
