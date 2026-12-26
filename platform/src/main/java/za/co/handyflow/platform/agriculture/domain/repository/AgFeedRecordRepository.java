package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgFeedRecord;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.Optional;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface AgFeedRecordRepository extends JpaRepository<AgFeedRecord, UUID> {

    @Query("SELECT f FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.id = :id")
    Optional<AgFeedRecord> findByTenantAndId(TenantId tenantId, UUID id);

    @Query("SELECT f FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.animalId = :animalId ORDER BY f.feedDate DESC, f.id DESC")
    Page<AgFeedRecord> findByAnimal(TenantId tenantId, UUID animalId, Pageable pageable);

    @Query("SELECT f FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.groupId = :groupId ORDER BY f.feedDate DESC, f.id DESC")
    Page<AgFeedRecord> findByGroup(TenantId tenantId, UUID groupId, Pageable pageable);

    // Backs AgCostReportingService — COALESCE so an animal/group with zero
    // feed records returns 0, not null, mirroring
    // VehicleServiceRepository.sumCostByVehicle().
    /** Feed cost of a farm's animals and groups dated inside a range. Rows are [animalId, groupId, cost]; exactly one of the two ids is set. */
    @Query("SELECT f.animalId, f.groupId, SUM(f.totalCost) FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.feedDate >= :from AND f.feedDate <= :to AND f.totalCost IS NOT NULL "
            + "AND (f.animalId IN (SELECT a.id FROM AgAnimal a WHERE a.tenantId = :tenantId AND a.farmId = :farmId AND a.deletedAt IS NULL) "
            + "OR f.groupId IN (SELECT g.id FROM AgGroup g WHERE g.tenantId = :tenantId AND g.farmId = :farmId AND g.deletedAt IS NULL)) "
            + "GROUP BY f.animalId, f.groupId")
    List<Object[]> sumCostBetweenForFarm(TenantId tenantId, UUID farmId, LocalDate from, LocalDate to);

    @Query("SELECT COALESCE(SUM(f.totalCost), 0) FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.animalId = :animalId")
    BigDecimal sumTotalCostByAnimal(TenantId tenantId, UUID animalId);

    @Query("SELECT COALESCE(SUM(f.totalCost), 0) FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.groupId = :groupId")
    BigDecimal sumTotalCostByGroup(TenantId tenantId, UUID groupId);

    // Trends: [feedDate, totalCost, animalId, groupId] in a date range. Same cost definition as the cost reports (totalCost).
    @Query("SELECT f.feedDate, f.totalCost, f.animalId, f.groupId FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND f.feedDate >= :startDate AND f.feedDate <= :endDate AND f.totalCost IS NOT NULL")
    List<Object[]> findCostsBetween(TenantId tenantId, LocalDate startDate, LocalDate endDate);

    // Feed types already recorded against this farm's animals and groups. Feeds the feed-type suggestions.
    @Query("SELECT DISTINCT f.feedType FROM AgFeedRecord f WHERE f.tenantId = :tenantId AND ("
            + "f.animalId IN (SELECT a.id FROM AgAnimal a WHERE a.tenantId = :tenantId AND a.farmId = :farmId) "
            + "OR f.groupId IN (SELECT g.id FROM AgGroup g WHERE g.tenantId = :tenantId AND g.farmId = :farmId))")
    List<String> findDistinctFeedTypesForFarm(TenantId tenantId, UUID farmId);
}
