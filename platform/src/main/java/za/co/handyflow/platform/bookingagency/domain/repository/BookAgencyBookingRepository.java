package za.co.handyflow.platform.bookingagency.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyBooking;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookAgencyBookingRepository extends JpaRepository<BookAgencyBooking, UUID> {

    @Query("SELECT b FROM BookAgencyBooking b WHERE b.tenantId = :tenantId AND b.id = :id")
    Optional<BookAgencyBooking> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * Candidate bookings to check for overlap — deliberately widened
     * beyond the exact requested window (any CONFIRMED booking for this
     * resource that starts before the requested end) rather than trying
     * to express the full overlap condition in JPQL. The actual
     * overlap check (BookAgencyBooking.overlaps()) runs in Java against
     * this candidate set — simpler and more obviously correct than a
     * denser SQL overlap predicate, at the cost of pulling a few more
     * rows than strictly necessary. Fine at the row counts a single
     * resource's booking calendar realistically has; revisit if that
     * assumption stops holding.
     */
    @Query("""
        SELECT b FROM BookAgencyBooking b
        WHERE b.resourceId = :resourceId AND b.status IN ('CONFIRMED','PENDING')
        AND b.startDatetime < :windowEnd AND b.endDatetime > :windowStart
        """)
    List<BookAgencyBooking> findConfirmedCandidatesForOverlapCheck(
            @Param("resourceId") UUID resourceId, @Param("windowStart") LocalDateTime windowStart, @Param("windowEnd") LocalDateTime windowEnd);

    /** The diary: this client's bookings that start from {@code from} (inclusive) up to {@code to} (exclusive), earliest first. */
    @Query("SELECT b FROM BookAgencyBooking b WHERE b.clientId = :clientId AND b.startDatetime >= :from AND b.startDatetime < :to ORDER BY b.startDatetime ASC")
    List<BookAgencyBooking> findDiary(@Param("clientId") UUID clientId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("SELECT b FROM BookAgencyBooking b WHERE b.clientId = :clientId ORDER BY b.startDatetime DESC")
    Page<BookAgencyBooking> findByClient(@Param("clientId") UUID clientId, Pageable pageable);

    /** Bookings that might need a reminder, across all tenants. A wide window; ReminderRules decides with each client's own clock. */
    @Query("SELECT b FROM BookAgencyBooking b WHERE b.status = 'CONFIRMED' AND b.reminderSentAt IS NULL AND b.customerEmail IS NOT NULL AND b.startDatetime > :from AND b.startDatetime <= :to ORDER BY b.startDatetime")
    List<BookAgencyBooking> findReminderCandidates(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Takes the reminder for this booking. Returns 1 for the one caller that got it, 0 for anyone else, so it can never go twice. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE BookAgencyBooking b SET b.reminderSentAt = :now WHERE b.id = :id AND b.reminderSentAt IS NULL AND b.status = 'CONFIRMED'")
    int claimReminder(@Param("id") UUID id, @Param("now") java.time.Instant now);

    /** Bookings that count for billing: made for this client, starting in the period, and not cancelled. */
    @Query("SELECT COUNT(b) FROM BookAgencyBooking b WHERE b.clientId = :clientId AND b.startDatetime >= :from AND b.startDatetime < :to AND b.status <> 'CANCELLED'")
    long countBillable(@Param("clientId") UUID clientId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** The bookings waiting for the client's approval that have not started yet, soonest first. */
    @Query("SELECT b FROM BookAgencyBooking b WHERE b.clientId = :clientId AND b.status = 'PENDING' AND b.startDatetime >= :from ORDER BY b.startDatetime")
    java.util.List<BookAgencyBooking> findWaiting(@Param("clientId") UUID clientId, @Param("from") LocalDateTime from);

    /** How many bookings are waiting for this client's approval and have not yet started. */
    @Query("SELECT COUNT(b) FROM BookAgencyBooking b WHERE b.clientId = :clientId AND b.status = 'PENDING' AND b.startDatetime >= :from")
    long countWaiting(@Param("clientId") UUID clientId, @Param("from") LocalDateTime from);

    /** Waiting bookings that might need a nudge, across all tenants. NudgeRules decides for each one. */
    @Query("SELECT b FROM BookAgencyBooking b WHERE b.status = 'PENDING' AND b.approvalNudgeCount < :max AND b.startDatetime > :from ORDER BY b.startDatetime")
    List<BookAgencyBooking> findNudgeCandidates(@Param("from") LocalDateTime from, @Param("max") int max);

    /** Takes the next nudge for this booking. Returns 1 for the one caller that got it, 0 for anyone else, so a nudge can never go twice. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE BookAgencyBooking b SET b.approvalNudgeCount = b.approvalNudgeCount + 1, b.approvalNudgedAt = :now WHERE b.id = :id AND b.status = 'PENDING' AND b.approvalNudgeCount = :count")
    int claimNudge(@Param("id") UUID id, @Param("count") int count, @Param("now") java.time.Instant now);

    /** Every booking of the business starting in a window, any client, cancelled ones left out. */
    @Query("SELECT b FROM BookAgencyBooking b WHERE b.tenantId = :tenantId AND b.startDatetime >= :from AND b.startDatetime < :to AND b.status <> 'CANCELLED' ORDER BY b.startDatetime")
    List<BookAgencyBooking> findAcrossClients(@Param("tenantId") UUID tenantId, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to, Pageable pageable);

    /** The booking behind a customer's private link. No tenant filter: the key is the whole proof. */
    Optional<BookAgencyBooking> findByManageToken(String manageToken);

    /** Stores a key when the booking has none. Does not clear the session: the caller adopts the key on its own copy. */
    @Modifying
    @Query(value = "UPDATE booka_bookings SET manage_token = :token WHERE id = :id AND manage_token IS NULL", nativeQuery = true)
    int setManageTokenIfAbsent(@Param("id") UUID id, @Param("token") String token);

    @Query("select b.manageToken from BookAgencyBooking b where b.id = :id")
    Optional<String> manageTokenOf(@Param("id") UUID id);
}
