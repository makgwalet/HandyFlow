package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreJobBrief;

import java.util.UUID;

public interface CreJobBriefRepository extends JpaRepository<CreJobBrief, UUID> {}
