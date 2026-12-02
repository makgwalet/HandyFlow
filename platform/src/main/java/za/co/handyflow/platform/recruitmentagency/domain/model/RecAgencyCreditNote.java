package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A credit against an invoice, usually after a guarantee failure. Never edited once issued. */
@Entity
@Table(name = "reca_credit_notes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyCreditNote {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "placement_id")
    private UUID placementId;

    @Column(name = "credit_note_number", nullable = false)
    private String creditNoteNumber;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "subtotal", nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "total", nullable = false, precision = 15, scale = 2)
    private BigDecimal total;

    @Column(name = "issued_by")
    private UUID issuedBy;

    @Column(name = "issued_by_name")
    private String issuedByName;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    public static RecAgencyCreditNote issue(UUID tenantId, UUID invoiceId, UUID placementId, String number, String reason,
                                            BigDecimal total, BigDecimal vatAmount, UUID issuedBy, String issuedByName) {
        RecAgencyCreditNote c = new RecAgencyCreditNote();
        c.tenantId = tenantId;
        c.invoiceId = invoiceId;
        c.placementId = placementId;
        c.creditNoteNumber = number;
        c.reason = reason;
        c.total = total;
        c.vatAmount = vatAmount;
        c.subtotal = total.subtract(vatAmount);
        c.issuedBy = issuedBy;
        c.issuedByName = issuedByName;
        c.issuedAt = Instant.now();
        return c;
    }
}
