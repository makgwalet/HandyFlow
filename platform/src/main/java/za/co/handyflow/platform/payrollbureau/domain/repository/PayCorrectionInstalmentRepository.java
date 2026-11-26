package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayCorrectionInstalment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayCorrectionInstalmentRepository extends JpaRepository<PayCorrectionInstalment, UUID> {

    @Query("SELECT i FROM PayCorrectionInstalment i WHERE i.tenantId = :tenantId AND i.correctionId = :correctionId ORDER BY i.sequence")
    List<PayCorrectionInstalment> findByCorrection(@Param("tenantId") UUID tenantId, @Param("correctionId") UUID correctionId);

    @Query("SELECT i FROM PayCorrectionInstalment i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<PayCorrectionInstalment> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT i FROM PayCorrectionInstalment i WHERE i.tenantId = :tenantId AND i.correctionId IN :ids ORDER BY i.sequence")
    List<PayCorrectionInstalment> findByCorrections(@Param("tenantId") UUID tenantId, @Param("ids") List<UUID> ids);
}
