// property/domain/repository/UnitRepository.java

package za.co.handyflow.platform.property.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.property.domain.model.Unit;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface UnitRepository extends JpaRepository<Unit, UUID> {

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.deletedAt IS NULL ORDER BY u.unitNumber")
    Page<Unit> findAllActive(TenantId tenantId, Pageable pageable);

    // Always tenant-filtered: a property id from another landlord must find nothing.
    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.property.id = :propertyId AND u.deletedAt IS NULL ORDER BY u.unitNumber")
    Page<Unit> findByProperty(TenantId tenantId, UUID propertyId, Pageable pageable);

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.id = :id AND u.deletedAt IS NULL")
    Optional<Unit> findActiveById(TenantId tenantId, UUID id);

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.status = :status AND u.deletedAt IS NULL ORDER BY u.unitNumber")
    Page<Unit> findByStatus(TenantId tenantId, String status, Pageable pageable);

    @Query("SELECT COUNT(u) > 0 FROM Unit u WHERE u.tenantId = :tenantId AND u.property.id = :propertyId AND u.unitNumber = :unitNumber AND u.deletedAt IS NULL")
    boolean unitNumberTaken(TenantId tenantId, UUID propertyId, String unitNumber);

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.property.id = :propertyId AND u.deletedAt IS NULL")
    java.util.List<Unit> findAllByProperty(TenantId tenantId, UUID propertyId);

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.property.id IN :ids AND u.deletedAt IS NULL ORDER BY u.unitNumber")
    Page<Unit> findAllActiveIn(TenantId tenantId, java.util.Collection<UUID> ids, Pageable pageable);

    @Query("SELECT u FROM Unit u WHERE u.tenantId = :tenantId AND u.property.id IN :ids AND u.status = :status AND u.deletedAt IS NULL ORDER BY u.unitNumber")
    Page<Unit> findByStatusIn(TenantId tenantId, java.util.Collection<UUID> ids, String status, Pageable pageable);
}
