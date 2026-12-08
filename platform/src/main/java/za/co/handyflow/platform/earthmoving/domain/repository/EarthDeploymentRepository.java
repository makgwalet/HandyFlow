package za.co.handyflow.platform.earthmoving.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.earthmoving.domain.model.EarthDeployment;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface EarthDeploymentRepository extends JpaRepository<EarthDeployment, UUID> {

    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.assetId = :assetId " +
            "ORDER BY d.deployedAt DESC")
    Page<EarthDeployment> findByAsset(TenantId tenantId, UUID assetId, Pageable pageable);

    // At most one of these should ever exist per asset at a time — deploy()
    // can only be called from AVAILABLE (see AssetStatus), so a second
    // deployment can't start while one is still open. Still written as a
    // list-then-take-first rather than assuming exactly one row, since
    // "should never happen" and "database guarantees it never happens" are
    // different claims — nothing stops a manual SQL edit from creating two.
    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.assetId = :assetId " +
            "AND d.returnedAt IS NULL ORDER BY d.deployedAt DESC")
    Optional<EarthDeployment> findOpenForAsset(TenantId tenantId, UUID assetId);

    /** The machine's most recently ended hires, newest first (page 0 size 1 for the latest). */
    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.assetId = :assetId AND d.returnedAt IS NOT NULL ORDER BY d.returnedAt DESC")
    java.util.List<EarthDeployment> findLatestClosed(TenantId tenantId, UUID assetId, Pageable pageable);

    /** Hires still out whose planned end date is the given day, across all companies (for the daily hire-ending reminder). */
    @Query("SELECT d FROM EarthDeployment d WHERE d.returnedAt IS NULL AND d.plannedEndDate = :day")
    java.util.List<EarthDeployment> findOpenEndingOn(java.time.LocalDate day);

    /** Ends the machine's open hire, if it has one. Returns true when a hire was closed. Same effect as a status change away from DEPLOYED. */
    default boolean closeOpen(TenantId tenantId, UUID assetId, String endReason) {
        return findOpenForAsset(tenantId, assetId).map(d -> { d.close(endReason); save(d); return true; }).orElse(false);
    }

    /** Deployments still missing a site link, or that name a client but have no customer link. */
    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND (d.siteId IS NULL OR (d.clientName IS NOT NULL AND d.customerId IS NULL)) ORDER BY d.deployedAt")
    java.util.List<EarthDeployment> findUnlinked(TenantId tenantId);

    @Query("SELECT COUNT(d) FROM EarthDeployment d WHERE d.tenantId = :tenantId")
    long countAll(TenantId tenantId);

    @Query("SELECT COUNT(d) FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.siteId IS NOT NULL")
    long countWithSite(TenantId tenantId);

    @Query("SELECT COUNT(d) FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.clientName IS NOT NULL AND TRIM(d.clientName) <> ''")
    long countWithClientText(TenantId tenantId);

    @Query("SELECT COUNT(d) FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.customerId IS NOT NULL")
    long countWithCustomer(TenantId tenantId);

    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.id = :id")
    java.util.Optional<EarthDeployment> findByTenantAndId(TenantId tenantId, java.util.UUID id);

    /** Deployments on the monthly billing run that were on hire at some point in [from, toExclusive). */
    @Query("SELECT d FROM EarthDeployment d WHERE d.tenantId = :tenantId AND d.autoBillingBasis IS NOT NULL " +
            "AND d.deployedAt < :toExclusive AND (d.returnedAt IS NULL OR d.returnedAt >= :from) ORDER BY d.deployedAt")
    java.util.List<EarthDeployment> findAutoBilled(TenantId tenantId, java.time.Instant from, java.time.Instant toExclusive);
}
