package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayInputPeriod;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayInputPeriodRepository extends JpaRepository<PayInputPeriod, UUID> {

    @Query("SELECT p FROM PayInputPeriod p WHERE p.tenantId = :tenantId AND p.id = :id")
    Optional<PayInputPeriod> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT p FROM PayInputPeriod p WHERE p.payClientId = :clientId ORDER BY p.periodStart DESC")
    List<PayInputPeriod> findByClient(@Param("clientId") UUID clientId);

    @Query("SELECT p FROM PayInputPeriod p WHERE p.payClientId = :clientId AND p.periodStart = :start AND p.periodEnd = :end")
    Optional<PayInputPeriod> findByClientAndPeriod(@Param("clientId") UUID clientId, @Param("start") LocalDate start, @Param("end") LocalDate end);

    /** Submitted periods the bureau has not closed yet, oldest first. */
    @Query("SELECT p FROM PayInputPeriod p WHERE p.tenantId = :tenantId AND p.status = 'SUBMITTED' ORDER BY p.submittedAt ASC")
    List<PayInputPeriod> findSubmitted(@Param("tenantId") UUID tenantId);

    /** Periods of any client whose pay date is in the range, for the SLA check. */
    @Query("SELECT p FROM PayInputPeriod p WHERE p.tenantId = :tenantId AND p.payDate >= :from")
    List<PayInputPeriod> findPayDateFrom(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from);

    /** Every tenant's open input periods whose cut-off falls from today to the date. For the daily reminder job. */
    @Query("SELECT p FROM PayInputPeriod p WHERE p.status = 'OPEN' AND p.cutoffDate IS NOT NULL AND p.cutoffDate >= :from AND p.cutoffDate <= :to")
    List<PayInputPeriod> findAllOpenWithCutoffBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
