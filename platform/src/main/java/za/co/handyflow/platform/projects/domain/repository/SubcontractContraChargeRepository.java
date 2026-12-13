package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractContraCharge;

import java.util.List;
import java.util.UUID;

public interface SubcontractContraChargeRepository extends JpaRepository<SubcontractContraCharge, UUID> {

    @Query("SELECT c FROM SubcontractContraCharge c WHERE c.claimId = :claimId")
    List<SubcontractContraCharge> findByClaim(@Param("claimId") UUID claimId);

    @Modifying
    @Query("DELETE FROM SubcontractContraCharge c WHERE c.claimId = :claimId")
    void deleteByClaim(@Param("claimId") UUID claimId);
}
