package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterview;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyInterviewRepository extends JpaRepository<RecAgencyInterview, UUID> {

    @Query("SELECT i FROM RecAgencyInterview i WHERE i.responseToken = :token")
    Optional<RecAgencyInterview> findByResponseToken(@Param("token") String token);

    @Query("SELECT i FROM RecAgencyInterview i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<RecAgencyInterview> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT i FROM RecAgencyInterview i WHERE i.tenantId = :tenantId AND i.requisitionId = :requisitionId ORDER BY i.scheduledAt DESC")
    List<RecAgencyInterview> findForRequisition(@Param("tenantId") UUID tenantId, @Param("requisitionId") UUID requisitionId);

    @Query("SELECT i FROM RecAgencyInterview i WHERE i.tenantId = :tenantId AND i.candidateId = :candidateId ORDER BY i.scheduledAt DESC")
    List<RecAgencyInterview> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Query("""
        SELECT i FROM RecAgencyInterview i
        WHERE i.tenantId = :tenantId AND i.status = 'SCHEDULED' AND i.scheduledAt >= :from AND i.scheduledAt < :until
        ORDER BY i.scheduledAt
    """)
    List<RecAgencyInterview> findBooked(@Param("tenantId") UUID tenantId, @Param("from") Instant from, @Param("until") Instant until);

    /** Another booking for the same person that overlaps the window being asked for (start of one before the end of the other). */
    @Query("""
        SELECT i FROM RecAgencyInterview i
        WHERE i.tenantId = :tenantId AND i.candidateId = :candidateId AND i.status = 'SCHEDULED'
          AND i.scheduledAt < :until AND i.scheduledAt > :earliestStart
    """)
    List<RecAgencyInterview> findNear(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId,
                                      @Param("earliestStart") Instant earliestStart, @Param("until") Instant until);

    /** Across every agency: booked interviews with an invite already sent that are coming up and have had no reminder. */
    @Query("""
        SELECT i FROM RecAgencyInterview i
        WHERE i.status = 'SCHEDULED' AND i.inviteSentAt IS NOT NULL AND i.inviteSentAt < :invitedBefore
          AND i.reminderSentAt IS NULL AND i.scheduledAt > :from AND i.scheduledAt <= :until
        ORDER BY i.scheduledAt
    """)
    List<RecAgencyInterview> findDueForReminder(@Param("from") Instant from, @Param("until") Instant until, @Param("invitedBefore") Instant invitedBefore);
}
