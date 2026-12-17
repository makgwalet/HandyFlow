package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** What happened to one uploaded offline sale. Written once; the only later change is a manager's decision on an exception or rejection. */
@Entity
@Table(name = "pos_offline_log")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosOfflineLogEntry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "device_id")                         private UUID deviceId;
    @Column(name = "client_transaction_id", length = 64) private String clientTransactionId;
    @Column(nullable = false, length = 12)              private String result;
    @Column(length = 300)                               private String reason;
    @Column(name = "sale_id")                           private UUID saleId;
    @Column(name = "local_number", length = 30)         private String localNumber;
    @Column(name = "sold_at")                           private Instant soldAt;
    @Column(name = "received_at", nullable = false)     private Instant receivedAt = Instant.now();
    @Column(length = 12)                                private String decision;
    @Column(name = "decided_by")                        private UUID decidedBy;
    @Column(name = "decided_at")                        private Instant decidedAt;
    @Column(name = "decision_note", length = 300)       private String decisionNote;
    @Column(columnDefinition = "text")                  private String payload;
    @Column(name = "stock_note", length = 300)          private String stockNote;

    public static PosOfflineLogEntry of(TenantId tenantId, UUID deviceId, String clientTransactionId, String result, String reason,
                                        UUID saleId, String localNumber, Instant soldAt, String payload) {
        PosOfflineLogEntry e = new PosOfflineLogEntry();
        e.tenantId = tenantId; e.deviceId = deviceId; e.clientTransactionId = clientTransactionId; e.result = result;
        e.reason = reason == null ? null : (reason.length() > 300 ? reason.substring(0, 300) : reason);
        e.saleId = saleId; e.localNumber = localNumber; e.soldAt = soldAt; e.payload = payload;
        return e;
    }

    /** O7: the sale was saved while stock was short; this is what was short, for whoever controls stock. */
    public PosOfflineLogEntry withStockNote(String note) {
        this.stockNote = note == null ? null : (note.length() > 300 ? note.substring(0, 300) : note);
        return this;
    }

    public boolean isDecided() { return decision != null; }

    /** O9: a manager posted the held sale. The log keeps that it was posted, by whom, and the sale it became. */
    public void post(UUID saleId, String stockNote, String note, UUID by) {
        this.saleId = saleId; withStockNote(stockNote);
        this.decision = "ACCEPTED"; this.decisionNote = note; this.decidedBy = by; this.decidedAt = Instant.now();
    }

    public void dismiss(String note, UUID by) { this.decision = "DISMISSED"; this.decisionNote = note; this.decidedBy = by; this.decidedAt = Instant.now(); }
}
