package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayLeaveType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayLeaveTypeRepository extends JpaRepository<PayLeaveType, UUID> {

    @Query("SELECT t FROM PayLeaveType t WHERE t.tenantId = :tenantId AND t.payClientId = :clientId ORDER BY t.name")
    List<PayLeaveType> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);

    @Query("SELECT t FROM PayLeaveType t WHERE t.tenantId = :tenantId AND t.id = :id")
    Optional<PayLeaveType> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
