package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractOrderLine;

import java.util.List;
import java.util.UUID;

public interface SubcontractOrderLineRepository extends JpaRepository<SubcontractOrderLine, UUID> {

    @Query("SELECT l FROM SubcontractOrderLine l WHERE l.orderId = :orderId ORDER BY l.lineNumber")
    List<SubcontractOrderLine> findByOrder(@Param("orderId") UUID orderId);

    @Modifying
    @Query("DELETE FROM SubcontractOrderLine l WHERE l.orderId = :orderId")
    void deleteByOrder(@Param("orderId") UUID orderId);
}
