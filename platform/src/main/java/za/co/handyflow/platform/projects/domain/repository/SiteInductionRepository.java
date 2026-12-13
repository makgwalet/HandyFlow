package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SiteInduction;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface SiteInductionRepository extends JpaRepository<SiteInduction, UUID> {

    @Query("SELECT s FROM SiteInduction s WHERE s.tenantId = :tenantId AND s.projectId = :projectId ORDER BY s.inductedOn DESC, s.createdAt DESC")
    List<SiteInduction> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    /**
     * Inductions that run out between {@code from} and {@code to} on live projects, unless the same person has a later induction that lasts longer.
     * Columns: tenant id, project name, person, last valid day.
     */
    @Query(value = """
            SELECT s.tenant_id, p.name, s.person_name, s.valid_until
            FROM project_site_inductions s
            JOIN projects p ON p.id = s.project_id
            WHERE s.valid_until BETWEEN :from AND :to
              AND p.status IN ('ACTIVE', 'ON_HOLD')
              AND NOT EXISTS (SELECT 1 FROM project_site_inductions n
                              WHERE n.project_id = s.project_id AND lower(n.person_name) = lower(s.person_name) AND n.id <> s.id
                                AND (n.valid_until IS NULL OR n.valid_until > s.valid_until))
            ORDER BY s.tenant_id, p.name, s.valid_until
            """, nativeQuery = true)
    List<Object[]> findRunningOut(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
