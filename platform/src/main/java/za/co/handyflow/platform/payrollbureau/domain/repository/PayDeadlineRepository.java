package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayDeadline;

import java.util.List;
import java.util.UUID;

public interface PayDeadlineRepository extends JpaRepository<PayDeadline, UUID> {

    @Query("SELECT d FROM PayDeadline d WHERE d.payClientId = :clientId ORDER BY d.adjustedDueDate ASC")
    List<PayDeadline> findByClient(@Param("clientId") UUID clientId);

    @Query("""
        SELECT COUNT(d) > 0 FROM PayDeadline d
        WHERE d.payClientId = :clientId AND d.deadlineType = :type
        AND d.periodYear = :year AND (d.periodMonth = :month OR (d.periodMonth IS NULL AND :month IS NULL))
    """)
    boolean existsForPeriod(@Param("clientId") UUID clientId, @Param("type") String type,
                            @Param("year") int year, @Param("month") Integer month);

    /** Every client's deadlines due in the range (by adjusted due date), soonest first. */
    @Query("SELECT d FROM PayDeadline d WHERE d.tenantId = :tenantId AND d.adjustedDueDate >= :from AND d.adjustedDueDate <= :to ORDER BY d.adjustedDueDate ASC")
    List<PayDeadline> findDueBetween(@Param("tenantId") UUID tenantId, @Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);

    /** Deadlines not yet filed that fall due on or before the date (overdue ones included). */
    @Query("SELECT d FROM PayDeadline d WHERE d.tenantId = :tenantId AND d.status <> 'FILED' AND d.adjustedDueDate <= :until ORDER BY d.adjustedDueDate ASC")
    List<PayDeadline> findUnfiledDueBy(@Param("tenantId") UUID tenantId, @Param("until") java.time.LocalDate until);

    @Query("SELECT d FROM PayDeadline d WHERE d.tenantId = :tenantId AND d.id = :id")
    java.util.Optional<PayDeadline> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Every tenant's unfiled deadlines falling due from today to the date. For the daily reminder job, which runs outside any tenant. */
    @Query("SELECT d FROM PayDeadline d WHERE d.status <> 'FILED' AND d.adjustedDueDate >= :from AND d.adjustedDueDate <= :to")
    List<PayDeadline> findAllUnfiledDueBetween(@Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to);
}
