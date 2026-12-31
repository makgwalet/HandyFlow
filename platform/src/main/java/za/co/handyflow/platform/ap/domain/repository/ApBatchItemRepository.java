package za.co.handyflow.platform.ap.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.ap.domain.model.ApBatchItem;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApBatchItemRepository extends JpaRepository<ApBatchItem, UUID> {

    List<ApBatchItem> findByBatchId(UUID batchId);

    Optional<ApBatchItem> findByBatchIdAndBillId(UUID batchId, UUID billId);

    /** Numbers of the batches that hold the bill now. A cancelled batch has let its bills go, and a paid one is finished. */
    @Query("SELECT b.batchNumber FROM ApBatchItem i JOIN ApEftBatch b ON b.id = i.batchId WHERE i.billId = :billId AND b.status IN ('DRAFT', 'SUBMITTED')")
    List<String> findOpenBatchesOf(UUID billId);

    @Transactional
    void deleteByBatchId(UUID batchId);
}
