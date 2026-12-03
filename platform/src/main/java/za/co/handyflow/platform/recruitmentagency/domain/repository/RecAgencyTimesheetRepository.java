package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimesheet;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyTimesheetRepository extends JpaRepository<RecAgencyTimesheet, UUID> {

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.assignmentId = :assignmentId ORDER BY t.weekStart DESC")
    List<RecAgencyTimesheet> findForAssignment(@Param("tenantId") UUID tenantId, @Param("assignmentId") UUID assignmentId);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.assignmentId = :assignmentId AND t.weekStart = :weekStart")
    Optional<RecAgencyTimesheet> findByWeek(@Param("tenantId") UUID tenantId, @Param("assignmentId") UUID assignmentId, @Param("weekStart") LocalDate weekStart);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.status = :status ORDER BY t.weekStart, t.submittedAt")
    List<RecAgencyTimesheet> findByStatus(@Param("tenantId") UUID tenantId, @Param("status") String status);
}
