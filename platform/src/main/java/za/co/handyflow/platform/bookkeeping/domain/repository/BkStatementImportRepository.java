package za.co.handyflow.platform.bookkeeping.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookkeeping.domain.model.BkStatementImport;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface BkStatementImportRepository extends JpaRepository<BkStatementImport, UUID> {

    @Query("SELECT i FROM BkStatementImport i WHERE i.tenantId.value = :#{#tenantId.value} AND i.bankAccountId = :bankAccountId " +
           "AND i.fileSha256 = :sha")
    Optional<BkStatementImport> findByFile(@Param("tenantId") TenantId tenantId, @Param("bankAccountId") UUID bankAccountId,
                                           @Param("sha") String sha);
}
