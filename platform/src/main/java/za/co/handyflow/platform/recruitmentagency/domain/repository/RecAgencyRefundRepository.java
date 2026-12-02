package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRefund;

import java.util.List;
import java.util.UUID;

public interface RecAgencyRefundRepository extends JpaRepository<RecAgencyRefund, UUID> {

    @Query("SELECT r FROM RecAgencyRefund r WHERE r.tenantId = :tenantId AND r.invoiceId = :invoiceId ORDER BY r.createdAt DESC")
    List<RecAgencyRefund> findForInvoice(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);
}
