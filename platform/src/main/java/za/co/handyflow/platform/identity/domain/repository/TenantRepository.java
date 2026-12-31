package za.co.handyflow.platform.identity.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.identity.domain.model.Tenant;

import java.util.Optional;
import java.util.UUID;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
    Optional<Tenant> findBySlug(String slug);
    Optional<Tenant> findByEmail(String email);
    boolean existsBySlug(String slug);
    boolean existsByEmail(String email);
    boolean existsByDocumentCode(String documentCode);

    /** Only the code, so that a company that has one is not locked for each document. */
    @Query("SELECT t.documentCode FROM Tenant t WHERE t.id = :id")
    Optional<String> findDocumentCode(UUID id);

    /**
     * One company at a time gets its first code. An advisory lock and not a lock on the company's row: the document that asks for the number may already hold that row through a
     * foreign key, and would wait for itself.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtextextended('tenant-document-code', 0)) AS text)", nativeQuery = true)
    String holdDocumentCodes();
}
