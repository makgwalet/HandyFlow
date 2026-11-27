package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayEmployeeAccess;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayEmployeeAccessRepository extends JpaRepository<PayEmployeeAccess, UUID> {

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.tokenHash = :hash")
    Optional<PayEmployeeAccess> findByTokenHash(@Param("hash") String hash);

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<PayEmployeeAccess> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.id = :id AND a.portalUserId = :portalUserId AND a.status = 'ACTIVE'")
    Optional<PayEmployeeAccess> findActiveForUser(@Param("id") UUID id, @Param("portalUserId") UUID portalUserId);

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.portalUserId = :portalUserId AND a.status = 'ACTIVE' ORDER BY a.acceptedAt")
    List<PayEmployeeAccess> findActiveByUser(@Param("portalUserId") UUID portalUserId);

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.tenantId = :tenantId AND a.payClientId = :clientId ORDER BY a.invitedAt DESC")
    List<PayEmployeeAccess> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);

    @Query("SELECT a FROM PayEmployeeAccess a WHERE a.payEmployeeId = :employeeId AND a.status IN ('INVITED','ACTIVE')")
    Optional<PayEmployeeAccess> findLiveForEmployee(@Param("employeeId") UUID employeeId);
}
