package za.co.handyflow.platform.bookingagency.domain.model;

import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/** One line of an invoice. The invoice's subtotal is the sum of its lines. */
@Entity
@Table(name = "booka_invoice_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyInvoiceLine {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "unit", nullable = false)
    private String unit;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 2)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "vat_type", length = 20) private String vatType;
    @Column(name = "vat_rate", precision = 5, scale = 2) private BigDecimal vatRate;
    @Column(name = "vat_amount", precision = 15, scale = 2) private BigDecimal vatAmount;
    @Column(name = "vat_reason", length = 300) private String vatReason;

    /** The VAT of this line. Nothing on an invoice made the old way, where the VAT is one amount for the whole. */
    public BookAgencyInvoiceLine vat(InvoiceVat.LineVat vat) {
        if (vat.type() == null) return this;
        this.vatType = vat.type().name();
        this.vatRate = vat.ratePercent();
        this.vatAmount = vat.vat();
        this.vatReason = vat.reason();
        return this;
    }

    public static BookAgencyInvoiceLine of(UUID tenantId, UUID invoiceId, int lineNo, BillingRules.Line l) {
        BookAgencyInvoiceLine x = new BookAgencyInvoiceLine();
        x.tenantId = tenantId;
        x.invoiceId = invoiceId;
        x.lineNo = lineNo;
        x.description = l.description().length() > 300 ? l.description().substring(0, 300) : l.description();
        x.unit = l.unit();
        x.quantity = l.quantity();
        x.unitPrice = l.unitPrice();
        x.amount = l.amount();
        return x;
    }
}
