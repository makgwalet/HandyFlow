package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.TyreFitment;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TyreFitmentRepository extends JpaRepository<TyreFitment, UUID> {

    @Query("SELECT f FROM TyreFitment f WHERE f.tenantId = :tenantId AND f.tyreId = :tyreId ORDER BY f.fittedAt DESC")
    List<TyreFitment> findByTyre(TenantId tenantId, UUID tyreId);

    @Query("SELECT f FROM TyreFitment f WHERE f.tenantId = :tenantId AND f.tyreId = :tyreId AND f.removedAt IS NULL")
    Optional<TyreFitment> findOpenByTyre(TenantId tenantId, UUID tyreId);

    /**
     * Tyre purchase price per vehicle, counted once: on the vehicle a tyre is first fitted to, in the period of that
     * first fitment. Later moves of the same tyre add nothing. Rows: [vehicleId, sum].
     */
    @Query("SELECT f.vehicleId, COALESCE(SUM(t.purchasePrice), 0) FROM TyreFitment f, Tyre t " +
            "WHERE t.id = f.tyreId AND f.tenantId = :tenantId AND t.tenantId = :tenantId AND t.purchasePrice IS NOT NULL " +
            "AND f.fittedAt >= :from AND f.fittedAt < :to " +
            "AND f.fittedAt = (SELECT MIN(f2.fittedAt) FROM TyreFitment f2 WHERE f2.tyreId = f.tyreId) " +
            "GROUP BY f.vehicleId")
    List<Object[]> sumFirstFitmentPriceByVehicle(TenantId tenantId, java.time.Instant from, java.time.Instant to);

    /** Every fitment of these tyres — used to find which vehicle a retread belongs to. */
    @Query("SELECT f FROM TyreFitment f WHERE f.tenantId = :tenantId AND f.tyreId IN :tyreIds")
    List<TyreFitment> findByTyres(TenantId tenantId, java.util.Collection<UUID> tyreIds);
}
