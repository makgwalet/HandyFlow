package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractClaimLine;

import java.util.List;
import java.util.UUID;

public interface SubcontractClaimLineRepository extends JpaRepository<SubcontractClaimLine, UUID> {

    @Query("SELECT l FROM SubcontractClaimLine l WHERE l.claimId = :claimId")
    List<SubcontractClaimLine> findByClaim(@Param("claimId") UUID claimId);
}
