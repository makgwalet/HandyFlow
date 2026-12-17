package za.co.handyflow.platform.supplychain.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCount;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScStockCountRepository extends JpaRepository<ScStockCount, UUID> {

    Optional<ScStockCount> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ScStockCount c WHERE c.id = :id AND c.tenantId = :tenantId")
    Optional<ScStockCount> lockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @Query("SELECT c FROM ScStockCount c WHERE c.tenantId = :tenantId ORDER BY c.createdAt DESC")
    List<ScStockCount> findRecent(@Param("tenantId") UUID tenantId, org.springframework.data.domain.Pageable page);

    @Query("SELECT c FROM ScStockCount c WHERE c.tenantId = :tenantId AND c.status = 'SUBMITTED' ORDER BY c.submittedAt")
    List<ScStockCount> findWaitingForReview(@Param("tenantId") UUID tenantId);

    /** The highest number in use, as an integer, for the next CNT-nnnnnn. Zero when there is none. */
    @Query(value = "SELECT COALESCE(MAX(CAST(SUBSTRING(count_number FROM 5) AS integer)), 0) FROM sc_stock_counts WHERE tenant_id = :tenantId", nativeQuery = true)
    int highestNumber(@Param("tenantId") UUID tenantId);
}
