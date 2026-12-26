package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgBudget;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgBudgetRepository extends JpaRepository<AgBudget, UUID> {

    @Query("SELECT b FROM AgBudget b WHERE b.tenantId = :tenantId AND b.id = :id")
    Optional<AgBudget> findByTenantAndId(TenantId tenantId, UUID id);

    @Query("SELECT b FROM AgBudget b WHERE b.tenantId = :tenantId AND b.farmId = :farmId ORDER BY b.seasonId, b.revision DESC, b.id")
    List<AgBudget> findForFarm(TenantId tenantId, UUID farmId);

    @Query("SELECT b FROM AgBudget b WHERE b.tenantId = :tenantId AND b.seasonId = :seasonId AND b.status = :status")
    Optional<AgBudget> findForSeasonWithStatus(TenantId tenantId, UUID seasonId, String status);

    @Query("SELECT b FROM AgBudget b WHERE b.tenantId = :tenantId AND b.farmId = :farmId AND b.kind = 'PERIOD' "
            + "AND b.periodStart = :start AND b.periodEnd = :end AND b.status = :status")
    Optional<AgBudget> findForPeriodWithStatus(TenantId tenantId, UUID farmId, LocalDate start, LocalDate end, String status);

    @Query("SELECT COALESCE(MAX(b.revision), 0) FROM AgBudget b WHERE b.tenantId = :tenantId AND b.farmId = :farmId AND b.kind = 'PERIOD' "
            + "AND b.periodStart = :start AND b.periodEnd = :end")
    int maxPeriodRevision(TenantId tenantId, UUID farmId, LocalDate start, LocalDate end);

    @Query("SELECT COALESCE(MAX(b.revision), 0) FROM AgBudget b WHERE b.tenantId = :tenantId AND b.seasonId = :seasonId")
    int maxRevision(TenantId tenantId, UUID seasonId);
}
