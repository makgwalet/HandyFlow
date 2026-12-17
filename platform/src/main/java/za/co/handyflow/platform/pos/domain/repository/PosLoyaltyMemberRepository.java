package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltyMember;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosLoyaltyMemberRepository extends JpaRepository<PosLoyaltyMember, UUID> {

    @Query("SELECT m FROM PosLoyaltyMember m WHERE m.tenantId = :tenantId AND m.customerId = :customerId")
    Optional<PosLoyaltyMember> findByCustomer(TenantId tenantId, UUID customerId);

    @Query("SELECT m FROM PosLoyaltyMember m WHERE m.tenantId = :tenantId ORDER BY m.enrolledAt DESC")
    List<PosLoyaltyMember> findRecent(TenantId tenantId, org.springframework.data.domain.Pageable page);

    /** Locks the member's row for the rest of the transaction, so two sales cannot change the same balance at once. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM PosLoyaltyMember m WHERE m.tenantId = :tenantId AND m.id = :id")
    Optional<PosLoyaltyMember> lockOne(TenantId tenantId, UUID id);

    /** Sets the balance after a new entry, only if it still equals what the caller read; returns 0 if another change got in first. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosLoyaltyMember m SET m.pointsBalance = :newBalance WHERE m.id = :id AND m.tenantId = :tenantId AND m.pointsBalance = :expected")
    int moveBalance(TenantId tenantId, UUID id, long expected, long newBalance);
}
