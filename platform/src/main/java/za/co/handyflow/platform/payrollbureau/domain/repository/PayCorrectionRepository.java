package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayCorrection;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayCorrectionRepository extends JpaRepository<PayCorrection, UUID> {

    @Query("SELECT c FROM PayCorrection c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<PayCorrection> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT c FROM PayCorrection c WHERE c.tenantId = :tenantId ORDER BY c.raisedAt DESC")
    List<PayCorrection> findAllByTenant(@Param("tenantId") UUID tenantId);

    @Query("SELECT COUNT(c) FROM PayCorrection c WHERE c.tenantId = :tenantId")
    long countByTenant(@Param("tenantId") UUID tenantId);

    /** Holds the company's numbers until the transaction ends, so that counting the rows and adding one gives each of two people their own. */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended(:key, 0)) AS text)", nativeQuery = true)
    String holdNumbers(@Param("key") String key);
}
