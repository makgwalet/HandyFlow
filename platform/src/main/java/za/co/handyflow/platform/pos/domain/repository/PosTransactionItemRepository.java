package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PosTransactionItemRepository extends JpaRepository<PosTransactionItem, UUID> {
    List<PosTransactionItem> findByTransactionId(UUID transactionId);

    // ── Margin (phase 2E). Revenue is ex-VAT (line total less its VAT). A line with no cost counts towards revenue only. ──
    // Columns: catalogue item, name, qty, revenue, revenue on costed lines, cost of costed lines.

    @Query("""
        SELECT i.catalogueItemId, i.itemName, SUM(i.qty), SUM(i.lineTotal - i.vatAmount),
               SUM(CASE WHEN i.unitCost IS NOT NULL THEN i.lineTotal - i.vatAmount ELSE 0 END),
               SUM(CASE WHEN i.unitCost IS NOT NULL THEN i.unitCost * i.qty ELSE 0 END)
        FROM PosTransactionItem i JOIN PosTransaction t ON t.id = i.transactionId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        GROUP BY i.catalogueItemId, i.itemName
        """)
    List<Object[]> marginSales(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT i.catalogueItemId, i.itemName, SUM(i.qty), SUM(i.lineTotal - i.vatAmount),
               SUM(CASE WHEN i.unitCost IS NOT NULL THEN i.lineTotal - i.vatAmount ELSE 0 END),
               SUM(CASE WHEN i.unitCost IS NOT NULL THEN i.unitCost * i.qty ELSE 0 END)
        FROM PosTransactionItem i JOIN PosTransaction t ON t.id = i.transactionId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        GROUP BY i.catalogueItemId, i.itemName
        """)
    List<Object[]> marginRefunds(TenantId tenantId, Instant from, Instant to);

    // ── Takings by tax class (T6). Columns: class (null = not recorded), net, VAT, gross. ──

    @Query("""
        SELECT i.taxClass, SUM(i.lineTotal - i.vatAmount), SUM(i.vatAmount), SUM(i.lineTotal)
        FROM PosTransactionItem i JOIN PosTransaction t ON t.id = i.transactionId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        GROUP BY i.taxClass
        """)
    List<Object[]> taxClassSales(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT i.taxClass, SUM(i.lineTotal - i.vatAmount), SUM(i.vatAmount), SUM(i.lineTotal)
        FROM PosTransactionItem i JOIN PosTransaction t ON t.id = i.transactionId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        GROUP BY i.taxClass
        """)
    List<Object[]> taxClassRefunds(TenantId tenantId, Instant from, Instant to);
}
