package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The few facts about an invoice that a document prints, copied out of the entity so the document
 * code is plain data in, text out (and testable without JPA).
 */
public record InvoiceFacts(
        UUID customerId, String number, InvoiceStatus status, String title, String notes,
        BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total,
        BigDecimal amountPaid, BigDecimal creditedAmount, BigDecimal writtenOffAmount, BigDecimal balanceDue,
        String walkinName, String walkinEmail, String walkinPhone,
        List<Item> items, String customerReference, String walkinAddress, String walkinVatNumber) {

    /** Without the walk-in customer's VAT number. */
    public InvoiceFacts(UUID customerId, String number, InvoiceStatus status, String title, String notes,
                        BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total,
                        BigDecimal amountPaid, BigDecimal creditedAmount, BigDecimal writtenOffAmount, BigDecimal balanceDue,
                        String walkinName, String walkinEmail, String walkinPhone, List<Item> items, String customerReference, String walkinAddress) {
        this(customerId, number, status, title, notes, subtotal, vatTotal, total, amountPaid, creditedAmount, writtenOffAmount, balanceDue,
                walkinName, walkinEmail, walkinPhone, items, customerReference, walkinAddress, null);
    }

    /** Without the walk-in customer's address. */
    public InvoiceFacts(UUID customerId, String number, InvoiceStatus status, String title, String notes,
                        BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total,
                        BigDecimal amountPaid, BigDecimal creditedAmount, BigDecimal writtenOffAmount, BigDecimal balanceDue,
                        String walkinName, String walkinEmail, String walkinPhone, List<Item> items, String customerReference) {
        this(customerId, number, status, title, notes, subtotal, vatTotal, total, amountPaid, creditedAmount, writtenOffAmount, balanceDue,
                walkinName, walkinEmail, walkinPhone, items, customerReference, null, null);
    }

    /** Without the customer's reference. */
    public InvoiceFacts(UUID customerId, String number, InvoiceStatus status, String title, String notes,
                        BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total,
                        BigDecimal amountPaid, BigDecimal creditedAmount, BigDecimal writtenOffAmount, BigDecimal balanceDue,
                        String walkinName, String walkinEmail, String walkinPhone, List<Item> items) {
        this(customerId, number, status, title, notes, subtotal, vatTotal, total, amountPaid, creditedAmount, writtenOffAmount, balanceDue,
                walkinName, walkinEmail, walkinPhone, items, null, null, null);
    }

    /** The same facts with other notes (the notes as printed, with the custom fields that print). */
    public InvoiceFacts withNotes(String newNotes) {
        return new InvoiceFacts(customerId, number, status, title, newNotes, subtotal, vatTotal, total, amountPaid, creditedAmount, writtenOffAmount,
                balanceDue, walkinName, walkinEmail, walkinPhone, items, customerReference, walkinAddress, walkinVatNumber);
    }

    public record Item(String description, String unit, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal vatRate, BigDecimal lineTotal, BigDecimal vatAmount, BigDecimal discountPercent) {
        /** Without a discount. */
        public Item(String description, String unit, BigDecimal quantity, BigDecimal unitPrice,
                    BigDecimal vatRate, BigDecimal lineTotal, BigDecimal vatAmount) {
            this(description, unit, quantity, unitPrice, vatRate, lineTotal, vatAmount, BigDecimal.ZERO);
        }
    }
}
