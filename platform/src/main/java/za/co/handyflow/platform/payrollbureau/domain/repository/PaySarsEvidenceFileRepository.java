package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PaySarsEvidenceFile;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaySarsEvidenceFileRepository extends JpaRepository<PaySarsEvidenceFile, UUID> {

    @Query("SELECT f FROM PaySarsEvidenceFile f WHERE f.tenantId = :tenantId AND f.id = :id")
    Optional<PaySarsEvidenceFile> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT f FROM PaySarsEvidenceFile f WHERE f.tenantId = :tenantId AND f.deadlineId IN :ids ORDER BY f.uploadedAt")
    List<PaySarsEvidenceFile> findByDeadlines(@Param("tenantId") UUID tenantId, @Param("ids") List<UUID> ids);
}
