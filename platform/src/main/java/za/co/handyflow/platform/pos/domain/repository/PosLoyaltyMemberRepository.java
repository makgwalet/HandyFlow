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
}
