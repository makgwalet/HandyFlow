package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.creative.domain.model.CreEnquiry;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface CreEnquiryRepository extends JpaRepository<CreEnquiry, UUID> {

    @Query("""
        SELECT e FROM CreEnquiry e
        WHERE e.tenantId = :tenantId AND e.deletedAt IS NULL
        AND (:status IS NULL OR e.status = :status)
        ORDER BY e.createdAt DESC
        """)
    Page<CreEnquiry> findAll(TenantId tenantId, String status, Pageable pageable);

    @Query("SELECT e FROM CreEnquiry e WHERE e.id = :id AND e.tenantId = :tenantId AND e.deletedAt IS NULL")
    Optional<CreEnquiry> findActive(UUID id, TenantId tenantId);
}
