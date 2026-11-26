package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayPaymentReturn;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayPaymentReturnRepository extends JpaRepository<PayPaymentReturn, UUID> {

    @Query("SELECT r FROM PayPaymentReturn r WHERE r.tenantId = :tenantId AND r.id = :id")
    Optional<PayPaymentReturn> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT r FROM PayPaymentReturn r WHERE r.tenantId = :tenantId AND r.payRunId = :runId ORDER BY r.returnedAt DESC")
    List<PayPaymentReturn> findByRun(@Param("tenantId") UUID tenantId, @Param("runId") UUID runId);

    @Query("SELECT r FROM PayPaymentReturn r WHERE r.tenantId = :tenantId AND r.status = 'RETURNED'")
    List<PayPaymentReturn> findOpen(@Param("tenantId") UUID tenantId);
}
