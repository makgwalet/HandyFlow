package za.co.handyflow.platform.bookingagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A credit note: reduces what one invoice still owes. Never edited or deleted once made. */
@Entity
@Table(name = "booka_credit_notes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyCreditNote {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "credit_number", nullable = false)
    private String creditNumber;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "subtotal", nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "total", nullable = false, precision = 15, scale = 2)
    private BigDecimal total;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static BookAgencyCreditNote create(UUID tenantId, BookAgencyInvoice invoice, String creditNumber, LocalDate issueDate, String reason,
                                              CreditRules.Split split, BigDecimal total, UUID by, String byName) {
        BookAgencyCreditNote c = new BookAgencyCreditNote();
        c.tenantId = tenantId;
        c.invoiceId = invoice.getId();
        c.clientId = invoice.getClientId();
        c.creditNumber = creditNumber;
        c.issueDate = issueDate;
        c.reason = reason.trim();
        c.subtotal = split.subtotal();
        c.vatAmount = split.vat();
        c.total = total;
        c.createdBy = by;
        c.createdByName = byName;
        c.createdAt = Instant.now();
        return c;
    }
}
