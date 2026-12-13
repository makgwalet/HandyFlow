package za.co.handyflow.platform.projects.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.WorkPermit;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkPermitRepository extends JpaRepository<WorkPermit, UUID> {

    @Query("SELECT p FROM WorkPermit p WHERE p.tenantId = :tenantId AND p.projectId = :projectId ORDER BY p.permitNumber DESC")
    List<WorkPermit> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM WorkPermit p WHERE p.tenantId = :tenantId AND p.projectId = :projectId AND p.id = :id")
    Optional<WorkPermit> findForUpdate(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(p.permitNumber), 0) FROM WorkPermit p WHERE p.projectId = :projectId")
    int maxNumber(@Param("projectId") UUID projectId);

    /** Permits still issued after their last valid day, on live projects. Columns: tenant id, project name, permit number, type, holder, last valid day. */
    @Query(value = """
            SELECT w.tenant_id, p.name, w.permit_number, w.permit_type, w.holder_name, w.valid_until
            FROM project_work_permits w
            JOIN projects p ON p.id = w.project_id
            WHERE w.status = 'ISSUED' AND w.valid_until < :today
              AND p.status IN ('ACTIVE', 'ON_HOLD')
            ORDER BY w.tenant_id, p.name, w.permit_number
            """, nativeQuery = true)
    List<Object[]> findOverdueToClose(@Param("today") LocalDate today);
}
