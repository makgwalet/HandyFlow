package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** What the bureau holds as proof for one filing deadline: eFiling reference, payment to SARS and SARS's outcome. */
@Entity
@Table(name = "pay_sars_evidence")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaySarsEvidence {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "deadline_id", nullable = false) private UUID deadlineId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "filing_reference") private String filingReference;
    @Column(name = "payment_amount", precision = 15, scale = 2) private BigDecimal paymentAmount;
    @Column(name = "paid_on") private LocalDate paidOn;
    @Column(name = "payment_reference") private String paymentReference;
    @Column(name = "outcome", nullable = false) private String outcome = "NONE";
    @Column(name = "outcome_note") private String outcomeNote;
    @Column(name = "updated_by") private UUID updatedBy;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();
    @Version private Long version;

    public static PaySarsEvidence forDeadline(UUID tenantId, UUID deadlineId, UUID clientId) {
        PaySarsEvidence e = new PaySarsEvidence();
        e.tenantId = tenantId; e.deadlineId = deadlineId; e.payClientId = clientId;
        return e;
    }

    public void setFiling(String reference, UUID by) { filingReference = reference.trim(); touch(by); }

    public void setPayment(BigDecimal amount, LocalDate on, String reference, UUID by) {
        paymentAmount = amount; paidOn = on; paymentReference = reference.trim(); touch(by);
    }

    public void setOutcome(String outcome, String note, UUID by) {
        this.outcome = outcome; this.outcomeNote = note == null || note.isBlank() ? null : note.trim(); touch(by);
    }

    private void touch(UUID by) { updatedBy = by; updatedAt = Instant.now(); }
}
