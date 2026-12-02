package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencySavedSearch;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencySavedSearchRepository extends JpaRepository<RecAgencySavedSearch, UUID> {

    @Query("SELECT s FROM RecAgencySavedSearch s WHERE s.tenantId = :tenantId ORDER BY lower(s.name)")
    List<RecAgencySavedSearch> findAllForTenant(@Param("tenantId") UUID tenantId);

    @Query("SELECT s FROM RecAgencySavedSearch s WHERE s.tenantId = :tenantId AND s.id = :id")
    Optional<RecAgencySavedSearch> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT s FROM RecAgencySavedSearch s WHERE s.tenantId = :tenantId AND lower(s.name) = lower(:name)")
    Optional<RecAgencySavedSearch> findByName(@Param("tenantId") UUID tenantId, @Param("name") String name);

    @Query("SELECT count(s) FROM RecAgencySavedSearch s WHERE s.tenantId = :tenantId")
    long countForTenant(@Param("tenantId") UUID tenantId);
}
