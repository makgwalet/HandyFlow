package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCard;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface AgJobCardRepository extends JpaRepository<AgJobCard, UUID> {

    @Query("SELECT c FROM AgJobCard c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<AgJobCard> findByTenantAndId(TenantId tenantId, UUID id);

    /**
     * One list for every screen. No parameter is ever null (a null parameter cannot be typed by Postgres): status "" means any status,
     * anyAssignee true means any person, allFarms true means any farm; {@code farmIds} is never empty (pass a placeholder id).
     */
    @Query("SELECT c FROM AgJobCard c WHERE c.tenantId = :tenantId "
            + "AND (:status = '' OR c.status = :status) "
            + "AND (:anyAssignee = true OR c.assignedTo = :assignee) "
            + "AND (:allFarms = true OR c.farmId IN :farmIds) "
            + "ORDER BY c.dueDate ASC NULLS LAST, c.createdAt DESC, c.id")
    Page<AgJobCard> search(TenantId tenantId, String status, boolean anyAssignee, UUID assignee,
                           boolean allFarms, Collection<UUID> farmIds, Pageable pageable);
}
