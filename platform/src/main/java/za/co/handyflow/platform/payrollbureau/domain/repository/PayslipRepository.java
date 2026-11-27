package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.Payslip;

import java.util.List;
import java.util.UUID;

public interface PayslipRepository extends JpaRepository<Payslip, UUID> {

    @org.springframework.data.jpa.repository.Modifying
    @Query("DELETE FROM Payslip p WHERE p.tenantId = :tenantId AND p.payRunId = :payRunId")
    void deleteByRun(@Param("tenantId") UUID tenantId, @Param("payRunId") UUID payRunId);


    /**
     * What UIF was already charged on for this employee in the calendar month of the run being processed: the sum of the
     * recorded UIF bases of their payslips in other processed runs whose pay date falls in the same month.
     */
    @Query("""
        SELECT COALESCE(SUM(p.uifBase), 0) FROM Payslip p, PayRun r
        WHERE p.payRunId = r.id AND p.tenantId = :tenantId AND p.payEmployeeId = :employeeId
          AND r.status IN ('CALCULATED','APPROVED','AWAITING_CLIENT','CLIENT_APPROVED','FINALISED') AND r.id <> :excludeRunId
          AND r.payDate >= :monthStart AND r.payDate <= :runPayDate
    """)
    java.math.BigDecimal sumUifBaseInMonth(@Param("tenantId") UUID tenantId, @Param("employeeId") UUID employeeId,
                                           @Param("excludeRunId") UUID excludeRunId,
                                           @Param("monthStart") java.time.LocalDate monthStart,
                                           @Param("runPayDate") java.time.LocalDate runPayDate);


    @Query("SELECT p FROM Payslip p WHERE p.tenantId = :tenantId AND p.payRunId = :payRunId")
    List<Payslip> findByPayRun(@Param("tenantId") UUID tenantId, @Param("payRunId") UUID payRunId);

    /** An employee's payslips from finalised runs, newest pay date first. Each row is the payslip then its run. */
    @Query("""
        SELECT p, r FROM Payslip p, PayRun r
        WHERE p.payRunId = r.id AND p.tenantId = :tenantId AND p.payEmployeeId = :employeeId AND r.status = 'FINALISED'
        ORDER BY r.payDate DESC
    """)
    List<Object[]> findFinalisedForEmployee(@Param("tenantId") UUID tenantId, @Param("employeeId") UUID employeeId);

    /** Regular taxable pay (per period) of an employee's earlier payslips this tax year, from runs still standing. */
    @Query("""
        SELECT COALESCE(SUM(p.regularTaxable), 0) FROM Payslip p, PayRun r
        WHERE p.payRunId = r.id AND p.tenantId = :tenantId AND p.payEmployeeId = :employeeId AND p.taxYear = :taxYear
          AND r.status IN ('CALCULATED','APPROVED','AWAITING_CLIENT','CLIENT_APPROVED','FINALISED') AND r.id <> :excludeRunId AND r.payDate <= :runPayDate
    """)
    java.math.BigDecimal sumRegularTaxable(@Param("tenantId") UUID tenantId, @Param("employeeId") UUID employeeId, @Param("taxYear") int taxYear,
                                           @Param("excludeRunId") UUID excludeRunId, @Param("runPayDate") java.time.LocalDate runPayDate);

    @Query("""
        SELECT COALESCE(SUM(p.payeRegular), 0) FROM Payslip p, PayRun r
        WHERE p.payRunId = r.id AND p.tenantId = :tenantId AND p.payEmployeeId = :employeeId AND p.taxYear = :taxYear
          AND r.status IN ('CALCULATED','APPROVED','AWAITING_CLIENT','CLIENT_APPROVED','FINALISED') AND r.id <> :excludeRunId AND r.payDate <= :runPayDate
    """)
    java.math.BigDecimal sumRegularPaye(@Param("tenantId") UUID tenantId, @Param("employeeId") UUID employeeId, @Param("taxYear") int taxYear,
                                        @Param("excludeRunId") UUID excludeRunId, @Param("runPayDate") java.time.LocalDate runPayDate);

    /** Earlier payslips this tax year that carry no year-to-date figures, because they were made before averaging existed. */
    @Query("""
        SELECT COUNT(p) FROM Payslip p, PayRun r
        WHERE p.payRunId = r.id AND p.tenantId = :tenantId AND p.payEmployeeId = :employeeId AND p.taxYear = :taxYear
          AND r.status IN ('CALCULATED','APPROVED','AWAITING_CLIENT','CLIENT_APPROVED','FINALISED') AND r.id <> :excludeRunId AND r.payDate <= :runPayDate
          AND p.regularTaxable IS NULL
    """)
    long countWithoutRegular(@Param("tenantId") UUID tenantId, @Param("employeeId") UUID employeeId, @Param("taxYear") int taxYear,
                             @Param("excludeRunId") UUID excludeRunId, @Param("runPayDate") java.time.LocalDate runPayDate);
}
