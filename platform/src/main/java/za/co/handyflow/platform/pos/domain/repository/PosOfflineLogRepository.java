package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosOfflineLogEntry;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosOfflineLogRepository extends JpaRepository<PosOfflineLogEntry, UUID> {

    /** An earlier send of this sale that was accepted, or is waiting as an exception. A rejected or dismissed one does not count, so a fixed sale can be sent again. */
    @Query("SELECT e FROM PosOfflineLogEntry e WHERE e.tenantId = :tenantId AND e.clientTransactionId = :key "
            + "AND (e.result = 'ACCEPTED' OR (e.result = 'EXCEPTION' AND e.decision IS NULL)) ORDER BY e.receivedAt")
    List<PosOfflineLogEntry> findLive(TenantId tenantId, String key);

    @Query("SELECT e FROM PosOfflineLogEntry e WHERE e.tenantId = :tenantId AND e.decision IS NULL "
            + "AND (e.result IN ('EXCEPTION','REJECTED') OR (e.result = 'ACCEPTED' AND e.stockNote IS NOT NULL)) ORDER BY e.receivedAt DESC")
    List<PosOfflineLogEntry> findOpen(TenantId tenantId, Pageable page);

    Optional<PosOfflineLogEntry> findByIdAndTenantId(UUID id, TenantId tenantId);
}
