package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployee;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayEmployeeRepository extends JpaRepository<PayEmployee, UUID> {

    @Query("""
        SELECT e FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
        ORDER BY e.lastName ASC
    """)
    List<PayEmployee> findActiveByClient(@Param("payClientId") UUID payClientId);

    @Query("""
        SELECT e FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.payGroupId IS NULL AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
        ORDER BY e.lastName ASC
    """)
    List<PayEmployee> findActiveUngrouped(@Param("payClientId") UUID payClientId);

    @Query("""
        SELECT e FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.payGroupId = :payGroupId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
        ORDER BY e.lastName ASC
    """)
    List<PayEmployee> findActiveByGroup(@Param("payClientId") UUID payClientId, @Param("payGroupId") UUID payGroupId);

    @Query("""
        SELECT e FROM PayEmployee e
        WHERE e.tenantId = :tenantId AND e.id = :id AND e.deletedAt IS NULL
    """)
    Optional<PayEmployee> findActiveById(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("""
        SELECT e FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
    """)
    List<PayEmployee> findAllActiveByClient(@Param("payClientId") UUID payClientId);

    /** Sum of all active employees' annual gross for one client — the SDL threshold check. */
    @Query("""
        SELECT COALESCE(SUM(e.grossSalary), 0) FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
    """)
    BigDecimal sumMonthlyGrossByClient(@Param("payClientId") UUID payClientId);

    /** Active employees per client for the whole bureau: rows of [clientId, count]. */
    @Query("SELECT e.payClientId, COUNT(e) FROM PayEmployee e WHERE e.tenantId = :tenantId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL GROUP BY e.payClientId")
    List<Object[]> countActiveByClient(@Param("tenantId") UUID tenantId);

    /** Active employees of one client with no tax number or incomplete bank details. */
    @Query("""
        SELECT COUNT(e) FROM PayEmployee e
        WHERE e.payClientId = :payClientId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL
        AND (e.taxNumber IS NULL OR e.taxNumber = '' OR e.bankName IS NULL OR e.bankName = ''
             OR e.bankAccountNumber IS NULL OR e.bankAccountNumber = '' OR e.bankBranchCode IS NULL OR e.bankBranchCode = '')
    """)
    long countMissingDetailsByClient(@Param("payClientId") UUID payClientId);

    @Query("SELECT COUNT(e) FROM PayEmployee e WHERE e.payClientId = :payClientId AND e.status = 'ACTIVE' AND e.deletedAt IS NULL")
    long countActiveForClient(@Param("payClientId") UUID payClientId);
}
