package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.Fine;
import za.co.handyflow.platform.fleet.domain.model.FineStatus;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FineRepository extends JpaRepository<Fine, UUID> {

    @Query("SELECT f FROM Fine f WHERE f.tenantId = :tenantId AND f.id = :id")
    Optional<Fine> findOne(TenantId tenantId, UUID id);

    @Query("SELECT COUNT(f) > 0 FROM Fine f WHERE f.tenantId = :tenantId AND f.noticeNumber = :noticeNumber")
    boolean existsByNotice(TenantId tenantId, String noticeNumber);

    @Query("SELECT f FROM Fine f WHERE f.tenantId = :tenantId AND (:status IS NULL OR f.status = :status) "
            + "AND (:vehicleId IS NULL OR f.vehicleId = :vehicleId) AND (:driverId IS NULL OR f.driverId = :driverId) ORDER BY f.offenceAt DESC")
    Page<Fine> search(TenantId tenantId, FineStatus status, UUID vehicleId, UUID driverId, Pageable pageable);

    /** For the daily deadline sweep, across tenants. */
    @Query("SELECT f FROM Fine f WHERE f.status IN :statuses")
    List<Fine> findAllByStatusIn(List<FineStatus> statuses);
}
