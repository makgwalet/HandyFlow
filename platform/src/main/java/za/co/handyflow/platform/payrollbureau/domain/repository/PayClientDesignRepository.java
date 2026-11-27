package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClientDesign;

import java.util.Optional;
import java.util.UUID;

public interface PayClientDesignRepository extends JpaRepository<PayClientDesign, UUID> {

    @Query("SELECT d FROM PayClientDesign d WHERE d.tenantId = :tenantId AND d.payClientId = :clientId")
    Optional<PayClientDesign> findByClient(@Param("tenantId") UUID tenantId, @Param("clientId") UUID clientId);
}
