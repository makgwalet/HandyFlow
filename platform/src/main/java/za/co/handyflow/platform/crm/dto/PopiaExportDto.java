package za.co.handyflow.platform.crm.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PopiaExportDto — the complete POPIA data subject export payload.
 *
 * This is the canonical structure for the JSON export file.
 * Every field maps directly to what POPIA Section 23 requires:
 * "all personal information held about the data subject."
 *
 * WHY nested records?
 * The export has clear sections: metadata (when, by whom), personal data
 * (the customer fields), and processing history (the activity log).
 * Flat DTOs lose this structure and make the JSON harder to read for
 * compliance officers or the Information Regulator.
 *
 * FIELD NAMING:
 * Fields use camelCase (standard JSON).  The export file itself has a
 * preamble comment (in the JSON via a "_comment" key) explaining each
 * section for non-technical readers.
 */
public record PopiaExportDto(

        UUID        customerId,

        /**
         * Timestamp of when this export was generated.
         * Required for audit purposes — the Information Regulator can ask
         * "when did you send this data to the subject?"
         */
        Instant     exportedAt,

        /**
         * ID of the staff member who generated the export.
         * Required — POPIA mandates accountability for who accesses data.
         */
        UUID        exportedBy,

        PersonalData personalData,

        List<ActivityEntry> processingHistory,

        /** Who owns the record and where it came from. */
        Origin origin,

        /** The people at this customer (contact persons), including their own contact details. */
        List<ContactEntry> contacts,

        /** Calls, emails, meetings and messages logged against the customer. */
        List<CommunicationEntry> communications,

        /** Consent and lawful-basis records, including withdrawals. */
        List<ConsentEntry> consents,

        /** Follow-up tasks about the customer. */
        List<FollowUpEntry> followUps,

        /** Deals recorded against the customer. */
        List<OpportunityEntry> opportunities,

        /** Values of the tenant's own custom fields, field key to value. */
        Map<String, String> customFields,

        /** Quotes, invoices and bookings held for the customer (reference, status, amount, date). */
        List<LinkedRecord> linkedRecords

) {

    public record Origin(UUID ownerId, String leadSource, String leadStage) {}

    public record ContactEntry(UUID id, String firstName, String lastName, String email, String phone, String jobTitle,
                               boolean primary, String notes, Instant createdAt, Instant deletedAt) {}

    public record CommunicationEntry(UUID id, String type, String direction, String summary, Instant occurredAt, UUID loggedBy) {}

    public record ConsentEntry(UUID id, String lawfulBasis, List<String> purposes, Instant consentedAt, String source, String evidence,
                               Instant withdrawnAt, String withdrawalReason, Instant retentionExpiresAt, Instant lastReviewedAt) {}

    public record FollowUpEntry(UUID id, String dueDate, String note, UUID assignedTo, Instant completedAt, String outcome, String priority, Instant createdAt) {}

    public record OpportunityEntry(UUID id, String name, String stage, java.math.BigDecimal amount, String expectedCloseDate,
                                   String lostReason, String lostNote, String notes, Instant closedAt, Instant createdAt) {}

    /** kind is QUOTE, INVOICE or BOOKING. */
    public record LinkedRecord(String kind, String reference, String status, java.math.BigDecimal total, Instant date) {}


    /**
     * PersonalData — every personal information field held on the customer.
     * deletedAt is included (if present) so the subject knows if/when
     * their record was soft-deleted.
     */
    public record PersonalData(
            UUID                id,
            String              name,
            String              email,
            String              phone,
            Map<String, String> address,
            String              taxNumber,
            String              notes,
            String              customerType,
            String              status,
            Set<String>         tags,
            Instant             createdAt,
            Instant             updatedAt,
            Instant             deletedAt    // null if not deleted
    ) {}

    /**
     * ActivityEntry — a single processing history event.
     * Shows WHAT was changed, WHEN, and BY WHOM.
     * This directly answers POPIA Section 23(1)(b):
     * "the identity of third parties who had access to the information."
     * In our case, "third parties" means other staff (performedBy).
     */
    public record ActivityEntry(
            UUID                    id,
            String                  activityType,
            Map<String, Object>     payload,      // what changed (field diffs)
            String                  note,
            UUID                    performedBy,  // null = system-automated
            Instant                 createdAt
    ) {}
}
