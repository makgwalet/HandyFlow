package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractRetentionRelease;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface SubcontractRetentionReleaseRepository extends JpaRepository<SubcontractRetentionRelease, UUID> {

    @Query("SELECT r FROM SubcontractRetentionRelease r WHERE r.orderId = :orderId ORDER BY r.releaseNumber")
    List<SubcontractRetentionRelease> findByOrder(@Param("orderId") UUID orderId);

    @Query("SELECT COALESCE(SUM(r.amount), 0) FROM SubcontractRetentionRelease r WHERE r.orderId = :orderId")
    BigDecimal sumByOrder(@Param("orderId") UUID orderId);

    @Query("SELECT COALESCE(MAX(r.releaseNumber), 0) FROM SubcontractRetentionRelease r WHERE r.orderId = :orderId")
    int maxNumber(@Param("orderId") UUID orderId);
}
