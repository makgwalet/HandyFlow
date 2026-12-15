package za.co.handyflow.platform.bookings.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @Query("""
            SELECT b FROM Booking b
            WHERE b.tenantId = :#{#tenantId.value}
              AND b.id = :id
            """)
    Optional<Booking> findByTenantAndId(TenantId tenantId, UUID id);

    /**
     * All active (non-cancelled) bookings for a staff member on a date.
     *
     * WHY a separate query from findConflicts?
     * SlotEngine needs ALL bookings on the day to check buffer overlap
     * across the whole schedule.  findConflicts takes a specific time range
     * (slot start/end) — it can't be reused for the "load all for the day"
     * case without awkward dummy parameters.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.staffId = :staffId
              AND b.bookingDate = :date
              AND b.status NOT IN ('CANCELLED', 'NO_SHOW')
            ORDER BY b.startTime
            """)
    List<Booking> findActiveOnDate(
            @Param("staffId") UUID staffId,
            @Param("date")    LocalDate date
    );

    /** Active bookings of the business itself (no staff person) on a date; used when a business has no staff records. */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.tenantId = :#{#tenantId.value}
              AND b.staffId IS NULL
              AND b.bookingDate = :date
              AND b.status NOT IN ('CANCELLED', 'NO_SHOW')
            ORDER BY b.startTime
            """)
    List<Booking> findActiveOnDateNoStaff(@Param("tenantId") TenantId tenantId, @Param("date") LocalDate date);

    /**
     * Find confirmed bookings whose reminder has not yet been sent,
     * scheduled for tomorrow.  Used by the reminder scheduler.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.tenantId = :#{#tenantId.value}
              AND b.status = 'CONFIRMED'
              AND b.reminderSent = false
              AND b.bookingDate = :tomorrow
            """)
    List<Booking> findUnremindedForDate(
            @Param("tenantId") TenantId tenantId,
            @Param("tomorrow") LocalDate tomorrow
    );

    /** Live bookings that might need a reminder, across all businesses, on or between two dates. BookingReminderRules decides for each one. */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.status IN ('PENDING', 'CONFIRMED')
              AND b.reminderSent = false
              AND b.clientEmail IS NOT NULL
              AND b.bookingDate >= :from AND b.bookingDate <= :to
            ORDER BY b.bookingDate, b.startTime
            """)
    List<Booking> findReminderCandidates(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Takes the reminder for this booking. Returns 1 for the one caller that got it and 0 for anyone else, so it can never go twice. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE Booking b SET b.reminderSent = true, b.reminderSentAt = :now WHERE b.id = :id AND b.reminderSent = false AND b.status IN ('PENDING', 'CONFIRMED')")
    int claimReminder(@Param("id") UUID id, @Param("now") java.time.Instant now);

    /**
     * Returns distinct tenant IDs that have at least one booking.
     * Used by schedulers to iterate tenants without importing TenantRepository.
     * Same pattern as CustomerRepository.findDistinctActiveTenantIds().
     */
    @Query(value = "SELECT DISTINCT b.tenant_id FROM bookings b", nativeQuery = true)
    List<UUID> findDistinctActiveTenantIds();


    /** The booking behind a customer's private manage link. */
    java.util.Optional<za.co.handyflow.platform.bookings.domain.model.Booking> findByManageToken(String manageToken);

    /** One booking, locked until the transaction ends, so two people cannot invoice it at the same time. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.tenantId = :#{#tenantId.value} AND b.id = :id")
    Optional<Booking> findByTenantAndIdForUpdate(TenantId tenantId, UUID id);
}
