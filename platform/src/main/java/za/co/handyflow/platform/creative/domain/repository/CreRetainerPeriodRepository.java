package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreRetainerPeriod;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreRetainerPeriodRepository extends JpaRepository<CreRetainerPeriod, UUID> {
    List<CreRetainerPeriod> findByTenantId(za.co.handyflow.platform.shared.TenantId tenantId);

    List<CreRetainerPeriod> findByRetainerIdOrderByPeriodDesc(UUID retainerId);

    Optional<CreRetainerPeriod> findByRetainerIdAndPeriod(UUID retainerId, LocalDate period);
}
