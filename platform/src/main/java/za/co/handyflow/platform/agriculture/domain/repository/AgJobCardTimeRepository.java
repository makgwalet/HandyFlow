package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCardTime;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgJobCardTimeRepository extends JpaRepository<AgJobCardTime, UUID> {

    @Query("SELECT t FROM AgJobCardTime t WHERE t.tenantId = :tenantId AND t.jobCardId = :jobCardId ORDER BY t.workDate, t.createdAt, t.id")
    List<AgJobCardTime> findForCard(TenantId tenantId, UUID jobCardId);

    @Query("SELECT t FROM AgJobCardTime t WHERE t.tenantId = :tenantId AND t.jobCardId IN :jobCardIds ORDER BY t.workDate, t.createdAt, t.id")
    List<AgJobCardTime> findForCards(TenantId tenantId, Collection<UUID> jobCardIds);

    @Query("SELECT t FROM AgJobCardTime t WHERE t.tenantId = :tenantId AND t.jobCardId = :jobCardId AND t.id = :id")
    Optional<AgJobCardTime> findByCardAndId(TenantId tenantId, UUID jobCardId, UUID id);
}
