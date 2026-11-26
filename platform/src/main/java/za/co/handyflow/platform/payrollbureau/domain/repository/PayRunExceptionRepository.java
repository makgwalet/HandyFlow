package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayRunException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayRunExceptionRepository extends JpaRepository<PayRunException, UUID> {

    @Query("SELECT e FROM PayRunException e WHERE e.tenantId = :tenantId AND e.id = :id")
    Optional<PayRunException> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT e FROM PayRunException e WHERE e.tenantId = :tenantId AND e.payRunId = :runId")
    List<PayRunException> findByRun(@Param("tenantId") UUID tenantId, @Param("runId") UUID runId);

    @Query("SELECT e FROM PayRunException e WHERE e.tenantId = :tenantId AND e.payRunId IN :runIds AND e.status <> 'CLEARED'")
    List<PayRunException> findLiveByRuns(@Param("tenantId") UUID tenantId, @Param("runIds") List<UUID> runIds);
}
