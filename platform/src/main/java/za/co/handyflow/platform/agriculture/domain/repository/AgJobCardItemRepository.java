package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCardItem;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgJobCardItemRepository extends JpaRepository<AgJobCardItem, UUID> {

    @Query("SELECT i FROM AgJobCardItem i WHERE i.tenantId = :tenantId AND i.jobCardId = :jobCardId ORDER BY i.position, i.id")
    List<AgJobCardItem> findForCard(TenantId tenantId, UUID jobCardId);

    @Query("SELECT i FROM AgJobCardItem i WHERE i.tenantId = :tenantId AND i.jobCardId IN :jobCardIds ORDER BY i.position, i.id")
    List<AgJobCardItem> findForCards(TenantId tenantId, Collection<UUID> jobCardIds);

    @Query("SELECT i FROM AgJobCardItem i WHERE i.tenantId = :tenantId AND i.jobCardId = :jobCardId AND i.id = :id")
    Optional<AgJobCardItem> findByCardAndId(TenantId tenantId, UUID jobCardId, UUID id);

    @Query("SELECT COUNT(i) FROM AgJobCardItem i WHERE i.tenantId = :tenantId AND i.jobCardId = :jobCardId")
    long countForCard(TenantId tenantId, UUID jobCardId);
}
