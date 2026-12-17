package za.co.handyflow.platform.supplychain.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** SC2. One count of one location. A closed or cancelled count is never edited. The rules that decide what happens live in StockCountRules. */
@Entity
@Table(name = "sc_stock_counts")
@Getter
@NoArgsConstructor
public class ScStockCount {

    @Id UUID id;
    @Column(name = "tenant_id",    nullable = false) UUID    tenantId;
    @Column(name = "count_number", nullable = false, length = 20) String countNumber;
    @Column(name = "location_id",  nullable = false) UUID    locationId;
    @Column(nullable = false, length = 12) String status = "DRAFT";
    @Column(nullable = false) boolean blind;
    @Column(length = 500) String notes;
    @Column(name = "created_by") UUID createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "submitted_by") UUID submittedBy;
    @Column(name = "submitted_at") Instant submittedAt;
    @Column(name = "closed_at") Instant closedAt;

    public static ScStockCount open(UUID tenantId, String countNumber, UUID locationId, boolean blind, String notes, UUID by, String byName) {
        ScStockCount c = new ScStockCount();
        c.id = UUID.randomUUID();
        c.tenantId = tenantId; c.countNumber = countNumber; c.locationId = locationId; c.blind = blind; c.notes = notes;
        c.createdBy = by; c.createdByName = byName; c.createdAt = Instant.now();
        return c;
    }

    public boolean isDraft() { return "DRAFT".equals(status); }
    public boolean isFinal() { return "CLOSED".equals(status) || "CANCELLED".equals(status); }

    /** DRAFT to SUBMITTED, or straight to CLOSED when nothing needs a manager. {@code nextStatus} comes from StockCountRules. */
    public void submit(String nextStatus, UUID by) {
        if (!isDraft()) throw new IllegalStateException("Only a draft count can be submitted");
        if (!"SUBMITTED".equals(nextStatus) && !"CLOSED".equals(nextStatus)) throw new IllegalArgumentException("Not a status a submit can lead to: " + nextStatus);
        Instant now = Instant.now();
        this.status = nextStatus; this.submittedBy = by; this.submittedAt = now;
        if ("CLOSED".equals(nextStatus)) this.closedAt = now;
    }

    /** SUBMITTED to CLOSED once no line is waiting. Closing twice is refused. */
    public void closeAfterReview() {
        if (!"SUBMITTED".equals(status)) throw new IllegalStateException("Only a submitted count can be closed after review");
        this.status = "CLOSED"; this.closedAt = Instant.now();
    }

    public void cancel() {
        if (!isDraft()) throw new IllegalStateException("Only a draft count can be cancelled");
        this.status = "CANCELLED";
    }
}
