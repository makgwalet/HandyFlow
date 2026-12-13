package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.ProjectClaimLine;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface ProjectClaimLineRepository extends JpaRepository<ProjectClaimLine, UUID> {

    @Query("SELECT l FROM ProjectClaimLine l WHERE l.claimId = :claimId")
    List<ProjectClaimLine> findByClaim(@Param("claimId") UUID claimId);

    /** Whether any claim (even a cancelled one) refers to this contract line. */
    @Query("SELECT COUNT(l) > 0 FROM ProjectClaimLine l WHERE l.contractLineId = :lineId")
    boolean anyForLine(@Param("lineId") UUID lineId);

    /** The most any live claim counts on this contract line. */
    @Query("""
            SELECT COALESCE(MAX(l.cumulativeAmount), 0) FROM ProjectClaimLine l, ProjectClaim c
            WHERE l.claimId = c.id AND c.status <> 'CANCELLED' AND l.contractLineId = :lineId
            """)
    BigDecimal highestClaimed(@Param("lineId") UUID lineId);
}
