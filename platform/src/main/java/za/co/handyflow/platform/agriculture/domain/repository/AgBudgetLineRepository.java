package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgBudgetLine;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface AgBudgetLineRepository extends JpaRepository<AgBudgetLine, UUID> {

    @Query("SELECT l FROM AgBudgetLine l WHERE l.tenantId = :tenantId AND l.budgetId = :budgetId ORDER BY l.category, l.id")
    List<AgBudgetLine> findForBudget(TenantId tenantId, UUID budgetId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM AgBudgetLine l WHERE l.tenantId = :tenantId AND l.budgetId = :budgetId")
    int deleteForBudget(TenantId tenantId, UUID budgetId);
}
