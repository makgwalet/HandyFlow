package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayLeaveAdjustment;

import java.util.List;
import java.util.UUID;

public interface PayLeaveAdjustmentRepository extends JpaRepository<PayLeaveAdjustment, UUID> {

    @Query("SELECT a FROM PayLeaveAdjustment a WHERE a.tenantId = :tenantId AND a.payClientId = :clientId ORDER BY a.createdAt DESC")
    List<PayLeaveAdjustment> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);
}
