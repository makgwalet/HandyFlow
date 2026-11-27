package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayLeaveRequest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayLeaveRequestRepository extends JpaRepository<PayLeaveRequest, UUID> {

    @Query("SELECT r FROM PayLeaveRequest r WHERE r.tenantId = :tenantId AND r.id = :id")
    Optional<PayLeaveRequest> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT r FROM PayLeaveRequest r WHERE r.tenantId = :tenantId ORDER BY r.startDate DESC, r.requestedAt DESC")
    List<PayLeaveRequest> findAllByTenant(@Param("tenantId") UUID tenantId);

    @Query("SELECT r FROM PayLeaveRequest r WHERE r.tenantId = :tenantId AND r.payClientId = :clientId ORDER BY r.startDate DESC, r.requestedAt DESC")
    List<PayLeaveRequest> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);
}
