package za.co.handyflow.platform.invoicing.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A request to write off (part of) an invoice as a bad debt, and what became of it. */
@Entity
@Table(name = "invoice_write_offs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InvoiceWriteOff {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "invoice_id", nullable = false) private UUID invoiceId;
    @Column(name = "seq", nullable = false) private int seq;
    @Column(name = "amount", nullable = false) private BigDecimal amount;
    @Column(name = "vat_amount", nullable = false) private BigDecimal vatAmount = BigDecimal.ZERO;
    @Column(name = "relief_claimed", nullable = false) private boolean reliefClaimed;
    @Column(name = "relief_note") private String reliefNote;
    @Column(name = "debt_sold", nullable = false) private boolean debtSold;
    @Column(name = "reason", nullable = false) private String reason;
    @Column(name = "status", nullable = false) private String status = "REQUESTED";
    @Column(name = "requested_by") private UUID requestedBy;
    @Column(name = "requested_at", nullable = false) private Instant requestedAt = Instant.now();
    @Column(name = "decided_by") private UUID decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note") private String decisionNote;
    @Column(name = "written_off_on") private LocalDate writtenOffOn;
    @Column(name = "recovered", nullable = false) private BigDecimal recovered = BigDecimal.ZERO;
    @Column(name = "recovered_vat", nullable = false) private BigDecimal recoveredVat = BigDecimal.ZERO;
    @Version private long version;

    public static InvoiceWriteOff request(UUID tenantId, UUID invoiceId, int seq, BigDecimal amount, String reason, boolean debtSold, UUID by) {
        InvoiceWriteOff w = new InvoiceWriteOff();
        w.tenantId = tenantId; w.invoiceId = invoiceId; w.seq = seq; w.amount = amount; w.reason = reason.trim(); w.debtSold = debtSold; w.requestedBy = by;
        return w;
    }

    /** Approved: the VAT relief decision is fixed here, on the day it is approved. */
    public void approve(UUID by, LocalDate on, boolean reliefClaimed, BigDecimal vat, String reliefNote) {
        this.status = "APPROVED"; this.decidedBy = by; this.decidedAt = Instant.now(); this.writtenOffOn = on;
        this.reliefClaimed = reliefClaimed; this.vatAmount = reliefClaimed ? vat : BigDecimal.ZERO; this.reliefNote = reliefClaimed ? null : reliefNote;
    }

    public void reject(UUID by, String note) {
        this.status = "REJECTED"; this.decidedBy = by; this.decidedAt = Instant.now(); this.decisionNote = note == null ? null : note.trim();
    }

    public void reverse(UUID by, String note) {
        this.status = "REVERSED"; this.decidedBy = by; this.decidedAt = Instant.now(); this.decisionNote = note == null ? null : note.trim();
    }

    public void recover(BigDecimal amount, BigDecimal vat) {
        this.recovered = this.recovered.add(amount);
        this.recoveredVat = this.recoveredVat.add(vat);
    }
}
