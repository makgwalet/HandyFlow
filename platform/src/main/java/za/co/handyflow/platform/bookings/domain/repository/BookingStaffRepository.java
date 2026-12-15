package za.co.handyflow.platform.bookings.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.bookings.domain.model.BookingStaff;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingStaffRepository extends JpaRepository<BookingStaff, UUID> {

    @Query("SELECT s FROM BookingStaff s WHERE s.tenantId = :#{#tenantId.value} AND s.active = true ORDER BY s.name")
    List<BookingStaff> findAllActive(TenantId tenantId);

    @Query("SELECT s FROM BookingStaff s WHERE s.tenantId = :#{#tenantId.value} AND s.id = :id")
    Optional<BookingStaff> findByTenantAndId(TenantId tenantId, UUID id);

    /** Locks the person's row until the end of the transaction, so two people booking them at once are checked one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM BookingStaff s WHERE s.tenantId = :#{#tenantId.value} AND s.id = :id")
    Optional<BookingStaff> findForUpdate(TenantId tenantId, UUID id);

    /** The staff member(s) linked to a login in this company (at most one, by a unique index). */
    @Query("SELECT s FROM BookingStaff s WHERE s.tenantId = :#{#tenantId.value} AND s.userId = :userId")
    java.util.List<BookingStaff> findByLogin(TenantId tenantId, UUID userId);
}
