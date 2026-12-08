package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.TripSuggestion;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TripSuggestionRepository extends JpaRepository<TripSuggestion, UUID> {

    @Query("SELECT s FROM TripSuggestion s WHERE s.tenantId = :tenantId AND s.id = :id")
    Optional<TripSuggestion> findByTenantAndId(TenantId tenantId, UUID id);

    @Query("SELECT s FROM TripSuggestion s WHERE s.tenantId = :tenantId AND s.status = :status ORDER BY s.startAt DESC")
    Page<TripSuggestion> findByStatus(TenantId tenantId, String status, Pageable pageable);

    @Query("SELECT COUNT(s) > 0 FROM TripSuggestion s WHERE s.vehicleId = :vehicleId AND s.startAt = :startAt")
    boolean existsForStart(UUID vehicleId, Instant startAt);

    @Query("SELECT COUNT(s) FROM TripSuggestion s WHERE s.tenantId = :tenantId AND s.status = 'PENDING'")
    long countPending(TenantId tenantId);
}
