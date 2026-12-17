package za.co.handyflow.platform.supplychain.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.supplychain.domain.model.ScCountPolicy;

import java.util.UUID;

public interface ScCountPolicyRepository extends JpaRepository<ScCountPolicy, UUID> {}
