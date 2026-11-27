package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayCertificateRelease;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PayCertificateReleaseRepository extends JpaRepository<PayCertificateRelease, UUID> {

    @Query("SELECT r FROM PayCertificateRelease r WHERE r.tenantId = :tenantId AND r.payClientId = :clientId ORDER BY r.taxYear DESC, r.period DESC")
    List<PayCertificateRelease> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);

    @Query("SELECT r FROM PayCertificateRelease r WHERE r.tenantId = :tenantId AND r.payClientId = :clientId AND r.period = :period AND r.taxYear = :taxYear")
    Optional<PayCertificateRelease> find(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId, @Param("period") String period, @Param("taxYear") int taxYear);
}
