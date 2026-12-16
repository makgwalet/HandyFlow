package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosPayment;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface PosPaymentRepository extends JpaRepository<PosPayment, UUID> {

    @Query("SELECT p FROM PosPayment p WHERE p.tenantId = :tenantId AND p.transactionId = :transactionId ORDER BY p.createdAt, p.id")
    List<PosPayment> findByTransaction(TenantId tenantId, UUID transactionId);

    @Query("SELECT COUNT(p) > 0 FROM PosPayment p WHERE p.tenantId = :tenantId AND p.direction = 'SALE' AND p.method = :method "
            + "AND p.providerRef = :ref AND p.status = 'CONFIRMED'")
    boolean saleRefUsed(TenantId tenantId, String method, String ref);

    /** Confirmed payment rows of one session, by method and direction (phase 2F). */
    @Query("SELECT p.method, p.direction, COUNT(p), COALESCE(SUM(p.amount), 0) FROM PosPayment p "
            + "WHERE p.tenantId = :tenantId AND p.sessionId = :sessionId AND p.status = 'CONFIRMED' GROUP BY p.method, p.direction")
    List<Object[]> sumBySession(TenantId tenantId, UUID sessionId);

    /** What has already been paid back against one original payment (refund rows that are not reversed). */
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM PosPayment p WHERE p.tenantId = :tenantId AND p.originalPaymentId = :originalId "
            + "AND p.direction = 'REFUND' AND p.status = 'CONFIRMED'")
    BigDecimal sumRefunded(TenantId tenantId, UUID originalId);
}
