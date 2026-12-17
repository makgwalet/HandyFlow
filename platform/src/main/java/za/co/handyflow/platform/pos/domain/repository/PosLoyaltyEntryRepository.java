package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyEntry;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosLoyaltyEntryRepository extends JpaRepository<PosLoyaltyEntry, UUID> {

    @Query("SELECT e FROM PosLoyaltyEntry e WHERE e.tenantId = :tenantId AND e.idempotencyKey = :key")
    Optional<PosLoyaltyEntry> findByKey(TenantId tenantId, String key);

    @Query("SELECT e FROM PosLoyaltyEntry e WHERE e.tenantId = :tenantId AND e.memberId = :memberId ORDER BY e.createdAt DESC, e.id")
    List<PosLoyaltyEntry> findByMember(TenantId tenantId, UUID memberId, org.springframework.data.domain.Pageable page);

    /** The true balance: the sum of the entries. */
    @Query("SELECT COALESCE(SUM(e.points), 0) FROM PosLoyaltyEntry e WHERE e.tenantId = :tenantId AND e.memberId = :memberId")
    long sumByMember(TenantId tenantId, UUID memberId);

    /** Members whose cached balance has drifted from their entries: should always be empty. */
    @Query("SELECT m.id FROM PosLoyaltyMember m WHERE m.tenantId = :tenantId AND m.pointsBalance <> "
            + "(SELECT COALESCE(SUM(e.points), 0) FROM PosLoyaltyEntry e WHERE e.memberId = m.id)")
    List<UUID> membersOutOfBalance(TenantId tenantId);

    /** Points of one type already booked against one sale (the sum, so reversals come back negative). */
    @Query("SELECT COALESCE(SUM(e.points), 0) FROM PosLoyaltyEntry e WHERE e.tenantId = :tenantId AND e.memberId = :memberId AND e.referenceId = :referenceId AND e.entryType = :type")
    long sumForSale(TenantId tenantId, UUID memberId, UUID referenceId, String type);

    /** Points of one entry type booked in a period (a reversal comes back negative). */
    @Query("SELECT COALESCE(SUM(e.points), 0) FROM PosLoyaltyEntry e WHERE e.tenantId = :tenantId AND e.entryType = :type AND e.createdAt >= :from AND e.createdAt < :to")
    long sumByTypeBetween(TenantId tenantId, String type, java.time.Instant from, java.time.Instant to);
}
