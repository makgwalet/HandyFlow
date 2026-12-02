package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;

import java.util.Optional;
import java.util.UUID;

public interface RecAgencyCandidateRepository extends JpaRepository<RecAgencyCandidate, UUID> {

    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<RecAgencyCandidate> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
        SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId
        AND (:search IS NULL OR LOWER(c.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.skills) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.currentTitle) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.city) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY c.updatedAt DESC
    """)
    Page<RecAgencyCandidate> search(@Param("tenantId") UUID tenantId, @Param("search") String search, Pageable pageable);

    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId")
    java.util.List<RecAgencyCandidate> findAllForTenant(@Param("tenantId") UUID tenantId);

    /**
     * Which pool view a candidate belongs to. AVAILABLE and IN_PROCESS both need an ACTIVE
     * candidate; IN_PROCESS means a live application (applied, screening, shortlisted) or a
     * live placement (submitted up to offered). Erased candidates are never listed.
     */
    String VIEW_FILTER = """
        AND c.status <> 'ERASED'
        AND (:view = 'ALL'
             OR (:view = 'PLACED' AND c.status = 'PLACED')
             OR (:view = 'DNC' AND c.status = 'DO_NOT_CONTACT')
             OR (:view = 'IN_PROCESS' AND c.status = 'ACTIVE' AND (
                    EXISTS (SELECT 1 FROM RecAgencyApplication a WHERE a.candidateId = c.id
                            AND a.stage IN ('APPLIED', 'SCREENING', 'SHORTLISTED'))
                 OR EXISTS (SELECT 1 FROM RecAgencyPlacement p WHERE p.candidateId = c.id
                            AND p.stage IN ('SUBMITTED', 'CLIENT_REVIEW', 'CLIENT_INTERVIEW', 'OFFERED'))))
             OR (:view = 'AVAILABLE' AND c.status = 'ACTIVE'
                 AND NOT EXISTS (SELECT 1 FROM RecAgencyApplication a WHERE a.candidateId = c.id
                            AND a.stage IN ('APPLIED', 'SCREENING', 'SHORTLISTED'))
                 AND NOT EXISTS (SELECT 1 FROM RecAgencyPlacement p WHERE p.candidateId = c.id
                            AND p.stage IN ('SUBMITTED', 'CLIENT_REVIEW', 'CLIENT_INTERVIEW', 'OFFERED'))))
        """;

    String SEARCH_FILTER = """
        AND (:search = '' OR LOWER(c.fullName) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.skills) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.currentTitle) LIKE LOWER(CONCAT('%', :search, '%'))
             OR LOWER(c.city) LIKE LOWER(CONCAT('%', :search, '%')))
        """;

    /** Sort comes from the Pageable, so the caller picks the order from a fixed list. */
    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId " + SEARCH_FILTER + VIEW_FILTER)
    Page<RecAgencyCandidate> searchView(@Param("tenantId") UUID tenantId, @Param("search") String search,
                                        @Param("view") String view, Pageable pageable);

    @Query("SELECT COUNT(c) FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId " + SEARCH_FILTER + VIEW_FILTER)
    long countView(@Param("tenantId") UUID tenantId, @Param("search") String search, @Param("view") String view);
}
