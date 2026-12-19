package za.co.handyflow.platform.insurancebrokerage.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InsBrokClientRepository extends JpaRepository<InsBrokClient, UUID> {

    @Query("SELECT c FROM InsBrokClient c WHERE c.tenantId = :tenantId AND c.deletedAt IS NULL ORDER BY c.clientName ASC")
    Page<InsBrokClient> findAllActive(@Param("tenantId") UUID tenantId, Pageable pageable);

    @Query("SELECT c FROM InsBrokClient c WHERE c.tenantId = :tenantId AND c.deletedAt IS NULL ORDER BY c.clientName ASC")
    List<InsBrokClient> findAllActiveList(@Param("tenantId") UUID tenantId);

    /** Limited to a person's scope. A flag switches each limit on, and the id of a limit that is off is a placeholder that is never compared. */
    @Query("SELECT c FROM InsBrokClient c WHERE c.tenantId = :tenantId AND (:useAdviser = false OR c.adviserUserId = :adviserId) "
            + "AND (:useBranch = false OR c.branchLabelId = :branchId) AND c.deletedAt IS NULL ORDER BY c.clientName ASC")
    Page<InsBrokClient> findAllActiveInScope(@Param("tenantId") UUID tenantId, @Param("useAdviser") boolean useAdviser, @Param("adviserId") UUID adviserId,
                                             @Param("useBranch") boolean useBranch, @Param("branchId") UUID branchId, Pageable pageable);

    @Query("SELECT c FROM InsBrokClient c WHERE c.tenantId = :tenantId AND (:useAdviser = false OR c.adviserUserId = :adviserId) "
            + "AND (:useBranch = false OR c.branchLabelId = :branchId) AND c.deletedAt IS NULL ORDER BY c.clientName ASC")
    List<InsBrokClient> findAllActiveListInScope(@Param("tenantId") UUID tenantId, @Param("useAdviser") boolean useAdviser, @Param("adviserId") UUID adviserId,
                                                 @Param("useBranch") boolean useBranch, @Param("branchId") UUID branchId);

    @Query("SELECT c FROM InsBrokClient c WHERE c.tenantId = :tenantId AND c.id = :id AND c.deletedAt IS NULL")
    Optional<InsBrokClient> findActiveById(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
