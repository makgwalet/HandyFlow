package za.co.handyflow.platform.accounting.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A supporting document kept against a journal entry. Removed by marking, never by losing the row. */
@Entity
@Table(name = "acc_journal_attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccJournalAttachment {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "journal_id", nullable = false) private UUID journalId;
    @Column(name = "file_name", nullable = false) private String fileName;
    @Column(name = "content_type", nullable = false) private String contentType;
    @Column(name = "size_bytes", nullable = false) private long sizeBytes;
    @Column(name = "storage_key", nullable = false) private String storageKey;
    @Column(name = "uploaded_by") private UUID uploadedBy;
    @Column(name = "uploaded_at", nullable = false) private Instant uploadedAt = Instant.now();
    @Column(name = "deleted_at") private Instant deletedAt;

    public static AccJournalAttachment of(UUID tenantId, UUID journalId, String name, String contentType, long size, String key, UUID by) {
        AccJournalAttachment a = new AccJournalAttachment();
        a.tenantId = tenantId; a.journalId = journalId; a.fileName = name; a.contentType = contentType;
        a.sizeBytes = size; a.storageKey = key; a.uploadedBy = by;
        return a;
    }

    public void markRemoved() { this.deletedAt = Instant.now(); }
}
