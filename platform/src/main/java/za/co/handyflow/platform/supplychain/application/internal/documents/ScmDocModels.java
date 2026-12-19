package za.co.handyflow.platform.supplychain.application.internal.documents;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Plain inputs for the Supply Chain documents. {@link ScmPdfService} copies entities into these, so the builders in
 * {@link ScmDocuments} never touch JPA and every layout rule can be tested with plain values.
 *
 * <p>Internal fields are deliberately absent: a purchase order's internal notes, exchange rate, budget line and the
 * supplier's full bank account never reach a model, so they can never reach paper.
 */
public final class ScmDocModels {

    private ScmDocModels() {}

    // ── shared ────────────────────────────────────────────────────────────────

    /** The issuing company: name, address and contact lines, a VAT line and the line printed in every footer. */
    public record Company(String name, List<String> lines, String taxLine, String footerLine, String email) {}

    public record Fact(String label, String value) {}

    public record Tile(String label, String value, String sub, ScmDocKit.Tone tone) {}

    /** A sign-off box. {@code stamp} prints inside the box (e.g. "Approved electronically 3 Dec 2026 14:05"). */
    public record Signatory(String role, String name, String date, String stamp) {}

    /** An address panel: "Supplier", "Deliver to", "Invoice to", "Paid to" … */
    public record Party(String label, String name, List<String> lines) {}

    // ── purchase order ────────────────────────────────────────────────────────

    public record PoLine(String item, String supplierSku, BigDecimal qty, BigDecimal unitCost, BigDecimal vatRate,
                         BigDecimal vatAmount, BigDecimal lineTotal, LocalDate expectedDelivery, String notes) {}

    /**
     * A purchase order as the supplier should see it. {@code status} is the PoStatus name; it decides the watermark
     * (DRAFT, NOT APPROVED, CANCELLED) and is never printed as a raw word.
     */
    public record PurchaseOrder(String number, int revision, String status,
                                LocalDate orderDate, LocalDate requiredBy, String currency, Integer paymentTermsDays,
                                String ourReference, String supplierReference,
                                Party supplier, Party deliverTo,
                                List<PoLine> lines, BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total,
                                String notes, String terms,
                                String approvedByName, Instant approvedAt, String raisedByName, Instant cancelledAt) {}

    // ── goods received note ───────────────────────────────────────────────────

    /** {@code stillDue} is the open quantity on the order line when printed; null when the line has no order line. */
    public record GrnLine(String item, BigDecimal qtyOrdered, BigDecimal qtyReceived, BigDecimal qtyRejected,
                          String rejectionReason, String condition, BigDecimal unitCost,
                          String lotNumber, LocalDate expiryDate, String serialNumbers, BigDecimal stillDue) {}

    public record GoodsReceipt(String number, String status, LocalDate receivedDate, String poNumber,
                               String deliveryNoteRef, String receivedByName, String currency,
                               Party supplier, Party receivedAt, List<GrnLine> lines, String notes,
                               Instant postedAt, Instant reversedAt, String reversalReason) {}

    // ── remittance advice ─────────────────────────────────────────────────────

    public record RemittanceLine(String supplierInvoiceRef, String ourReference, LocalDate invoiceDate, String poNumber,
                                 LocalDate dueDate, BigDecimal invoiceTotal, BigDecimal amountPaid) {}

    /** {@code bankLine} is the bank and masked account only ("FNB ****4321"), never the full number. */
    public record Remittance(String paymentReference, LocalDate paidOn, String currency, Party payee, String bankLine,
                             List<RemittanceLine> lines) {}
}
