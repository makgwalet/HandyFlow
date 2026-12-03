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

    /**
     * The narrowing filters of the pool screen. An empty string (or 0) means "do not filter on this".
     * Skills are matched as whole skills by their search keys (so "Java" does not find "JavaScript" and "JS" finds "JavaScript"); every skill given must be there. The parameters hold keys, not display text.
     */
    String EXTRA_FILTER = """
        AND (:city = '' OR LOWER(c.city) LIKE LOWER(CONCAT('%', :city, '%')))
        AND (:province = '' OR c.province = :province)
        AND (:notice = '' OR c.noticePeriod = :notice)
        AND (:workAuth = '' OR c.workAuthorisation = :workAuth)
        AND (:minYears = 0 OR c.yearsExperience >= :minYears)
        AND (:hasCv = '' OR c.cvStorageKey IS NOT NULL OR c.cvEvidenceId IS NOT NULL)
        AND (:skillA = '' OR c.skillsKey LIKE CONCAT('%|', :skillA, '|%'))
        AND (:skillB = '' OR c.skillsKey LIKE CONCAT('%|', :skillB, '|%'))
        AND (:skillC = '' OR c.skillsKey LIKE CONCAT('%|', :skillC, '|%'))
        """;

    /** Sort comes from the Pageable, so the caller picks the order from a fixed list. */
    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId " + SEARCH_FILTER + VIEW_FILTER + EXTRA_FILTER)
    Page<RecAgencyCandidate> searchView(@Param("tenantId") UUID tenantId, @Param("search") String search,
                                        @Param("view") String view, @Param("city") String city,
                                        @Param("province") String province, @Param("notice") String notice,
                                        @Param("workAuth") String workAuth, @Param("minYears") int minYears,
                                        @Param("hasCv") String hasCv, @Param("skillA") String skillA,
                                        @Param("skillB") String skillB, @Param("skillC") String skillC,
                                        Pageable pageable);

    @Query("SELECT COUNT(c) FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId " + SEARCH_FILTER + VIEW_FILTER + EXTRA_FILTER)
    long countView(@Param("tenantId") UUID tenantId, @Param("search") String search, @Param("view") String view,
                   @Param("city") String city, @Param("province") String province, @Param("notice") String notice,
                   @Param("workAuth") String workAuth, @Param("minYears") int minYears, @Param("hasCv") String hasCv,
                   @Param("skillA") String skillA, @Param("skillB") String skillB, @Param("skillC") String skillC);

    /** The people a role can be matched against: active candidates, most recently touched first. */
    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.tenantId = :tenantId AND c.status = 'ACTIVE' ORDER BY c.updatedAt DESC")
    java.util.List<RecAgencyCandidate> findActiveForMatching(@Param("tenantId") UUID tenantId, Pageable pageable);

    /** Candidates saved before skill search keys existed; the start-up backfill fills them in. */
    @Query("SELECT c FROM RecAgencyCandidate c WHERE c.skills IS NOT NULL AND c.skillsKey IS NULL")
    java.util.List<RecAgencyCandidate> findNeedingSkillsKey(Pageable pageable);
}
