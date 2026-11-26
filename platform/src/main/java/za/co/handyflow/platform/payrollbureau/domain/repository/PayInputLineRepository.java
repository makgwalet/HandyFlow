package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayInputLine;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayInputLineRepository extends JpaRepository<PayInputLine, UUID> {

    @Query("SELECT l FROM PayInputLine l WHERE l.periodId = :periodId ORDER BY l.createdAt ASC")
    List<PayInputLine> findByPeriod(@Param("periodId") UUID periodId);

    @Query("SELECT l FROM PayInputLine l WHERE l.tenantId = :tenantId AND l.id = :id")
    Optional<PayInputLine> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT l FROM PayInputLine l WHERE l.periodId IN :periodIds")
    List<PayInputLine> findByPeriods(@Param("periodIds") Collection<UUID> periodIds);
}
