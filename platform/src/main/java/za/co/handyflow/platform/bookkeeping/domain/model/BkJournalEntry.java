package za.co.handyflow.platform.bookkeeping.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A client's own journal entry — mirrors {@code accounting.AccJournalEntry}'s
 * shape/lifecycle (DRAFT -> POSTED, balance validation) but scoped by
 * {@code clientId} and belonging to a {@code BkPeriod}, matching
 * {@code accountant}'s own {@code prac_journals} concept (a client-scoped
 * journal tied to a period) rather than {@code accounting}'s tenant-owned
 * one. Lines are a child collection, cascade ALL, exactly like {@code
 * AccJournalEntry.lines}.
 */
@Entity
@Table(name = "bk_journal_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BkJournalEntry {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "period_id", nullable = false)
    private UUID periodId;

    @Column(name = "entry_number", nullable = false, unique = true)
    private String entryNumber;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate;

    private String description;
    private String reference;

    @Column(name = "entry_type", nullable = false)
    private String entryType = "MANUAL";

    @Column(nullable = false)
    private String status = "DRAFT"; // DRAFT, POSTED

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Who posted it, and whether that was the person who prepared it (with the reason they gave). */
    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "self_posted", nullable = false)
    private boolean selfPosted = false;

    @Column(name = "self_post_reason")
    private String selfPostReason;

    /** Reversal links: a reversal points at the journal it reverses, and the reversed journal points back at its reversal. */
    @Column(name = "reverses_entry_id")
    private UUID reversesEntryId;

    @Column(name = "reversed_by_entry_id")
    private UUID reversedByEntryId;

    @Column(name = "reversal_reason")
    private String reversalReason;

    /** Who last edited this draft and when. Someone who edited another person's draft counts as a preparer for the separate-posting rule. */
    @Column(name = "last_edited_by")
    private UUID lastEditedBy;

    @Column(name = "last_edited_at")
    private Instant lastEditedAt;

    @Version
    private Long version;

    @OneToMany(mappedBy = "journalEntry", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("sortOrder ASC")
    private List<BkJournalLine> lines = new ArrayList<>();

    public static BkJournalEntry create(TenantId tenantId, UUID clientId, UUID periodId, String entryNumber,
                                         LocalDate entryDate, String description, String reference,
                                         String entryType, UUID createdBy) {
        BkJournalEntry e = new BkJournalEntry();
        e.tenantId = tenantId;
        e.clientId = clientId;
        e.periodId = periodId;
        e.entryNumber = entryNumber;
        e.entryDate = entryDate;
        e.description = description;
        e.reference = reference;
        e.entryType = entryType != null ? entryType : "MANUAL";
        e.createdBy = createdBy;
        e.status = "DRAFT";
        e.createdAt = Instant.now();
        return e;
    }

    public void addLine(BkJournalLine line) { this.lines.add(line); }

    /** Changes a draft in place: its date, words and lines. The number, the creator and the history stay. Posted entries are reversed, never edited. */
    public void edit(UUID periodId, LocalDate entryDate, String description, String reference, List<BkJournalLine> newLines, UUID by) {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a DRAFT entry can be edited — current status: " + status);
        this.periodId = periodId;
        this.entryDate = entryDate;
        this.description = description;
        this.reference = reference;
        this.lines.clear();
        this.lines.addAll(newLines);
        this.lastEditedBy = by;
        this.lastEditedAt = Instant.now();
    }

    public BigDecimal getTotalDebit() {
        return lines.stream().map(BkJournalLine::getDebitAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalCredit() {
        return lines.stream().map(BkJournalLine::getCreditAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean isBalanced() {
        return getTotalDebit().compareTo(getTotalCredit()) == 0;
    }

    public void post() { post(null, false, null); }

    public void post(UUID by, boolean selfPosted, String selfPostReason) {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only DRAFT entries can be posted — current status: " + status);
        if (!isBalanced()) throw new IllegalStateException("Journal does not balance");
        this.status = "POSTED";
        this.postedAt = Instant.now();
        this.postedBy = by;
        this.selfPosted = selfPosted;
        this.selfPostReason = selfPosted ? selfPostReason : null;
    }

    public void markReversalOf(UUID originalId, String reason) { this.reversesEntryId = originalId; this.reversalReason = reason; }

    public void markReversedBy(UUID reversalId) {
        if (!"POSTED".equals(status)) throw new IllegalStateException("Only a posted entry can be reversed");
        if (reversedByEntryId != null) throw new IllegalStateException("This entry has already been reversed");
        this.reversedByEntryId = reversalId;
    }

    /** Soft-deletes a draft. Posted entries are reversed, never deleted. */
    public void discard() {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a DRAFT entry can be deleted — current status: " + status);
        this.deletedAt = java.time.Instant.now();
    }

    public boolean isDeleted() { return deletedAt != null; }
}
