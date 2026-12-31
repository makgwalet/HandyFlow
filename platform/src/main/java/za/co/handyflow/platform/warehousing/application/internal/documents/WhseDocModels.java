package za.co.handyflow.platform.warehousing.application.internal.documents;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Plain inputs of the Warehousing documents: what to print, already read and checked, with no JPA or Spring in sight. */
public final class WhseDocModels {

    private WhseDocModels() {}

    /** The operator on the letterhead. {@code vatNumber} is the bare number; {@code taxLine} is how it is printed. */
    public record Company(String name, List<String> lines, String vatNumber, String taxLine, String footerLine, String phone,
                          String email, Bank bank) {}

    /** Where clients pay. Any part may be null; {@link #complete()} says whether it is enough to pay into. */
    public record Bank(String bankName, String accountNumber, String branchCode) {
        public boolean complete() { return !WhseDocKit.blank(bankName) && !WhseDocKit.blank(accountNumber); }
    }

    public record Fact(String label, String value) {}

    public record Tile(String label, String value, String sub, WhseDocKit.Tone tone) {}

    public record Signatory(String role, String name, String date, String stamp) {}

    public record Party(String label, String name, List<String> lines) {}

    // ── invoice ───────────────────────────────────────────────────────────────

    /** Storage of one item at one rate: {@code unitDays} is chargeable units added up over the days, free units left out. */
    public record StorageLine(String sku, String description, int days, BigDecimal unitDays, BigDecimal freeUnitDays,
                              BigDecimal monthlyRate, int daysPerMonth, BigDecimal amount) {}

    /** Fixed fee for occupied pallet or bin positions at one monthly fee. */
    public record PositionLine(int positions, int positionDays, BigDecimal monthlyFee, int daysPerMonth, BigDecimal amount) {}

    /** One handling charge, already worded and formatted (WhseInvoiceChargeRules). */
    public record HandlingLine(String date, String description, String quantity, String unitPrice, String amount, boolean isTotal) {
        public HandlingLine(String date, String description, String quantity, String unitPrice, String amount) {
            this(date, description, quantity, unitPrice, amount, false);
        }
        public static HandlingLine total(String amount) { return new HandlingLine("", "Total handling", "", "", amount, true); }
    }

    /** A line of the invoice summary; subtotal, VAT and totals are worked out by the builder from the invoice's own figures. */
    public record SummaryLine(String label, BigDecimal amount) {}

    public record Invoice(String number, String status, LocalDate invoiceDate, LocalDate dueDate, LocalDate firstDay, LocalDate lastDay,
                          String site, Party billedTo, String clientVatNumber, List<SummaryLine> charges, BigDecimal subtotal,
                          BigDecimal vat, BigDecimal total, BigDecimal paid, BigDecimal goodsStorage, BigDecimal positionFees, List<StorageLine> storage, List<PositionLine> positions,
                          List<HandlingLine> handling, String handlingNote, boolean minimumApplied, String vatType, BigDecimal vatRate) {
        /** An invoice from before the company's VAT setting counted in every module. */
        public Invoice(String number, String status, LocalDate invoiceDate, LocalDate dueDate, LocalDate firstDay, LocalDate lastDay,
                       String site, Party billedTo, String clientVatNumber, List<SummaryLine> charges, BigDecimal subtotal,
                       BigDecimal vat, BigDecimal total, BigDecimal paid, BigDecimal goodsStorage, BigDecimal positionFees, List<StorageLine> storage, List<PositionLine> positions,
                       List<HandlingLine> handling, String handlingNote, boolean minimumApplied) {
            this(number, status, invoiceDate, dueDate, firstDay, lastDay, site, billedTo, clientVatNumber, charges, subtotal, vat, total, paid, goodsStorage, positionFees,
                    storage, positions, handling, handlingNote, minimumApplied, null, null);
        }

        /** Whether the document shows net, VAT and total. */
        public boolean showsVat() { return vat != null && vat.signum() > 0 || vatType != null && !"NOT_REGISTERED".equals(vatType); }
    }

    // ── packing slip ──────────────────────────────────────────────────────────

    public record LotQty(String lotNumber, LocalDate expiry, BigDecimal qty) {}

    public record SlipLine(String sku, String description, String barcode, String uom, BigDecimal ordered, BigDecimal shipped,
                           BigDecimal backordered, List<LotQty> lots, List<String> serials, Care care) {}

    /** How goods must be handled, from the item master. */
    public record Care(boolean hazardous, boolean fragile, String temperatureClass) {}

    public record Pack(int number, String type, Integer lengthMm, Integer widthMm, Integer heightMm, BigDecimal grossKg) {}

    public record PackingSlip(String orderReference, String status, LocalDate orderDate, LocalDate requestedShipDate, LocalDate shippedDate,
                              String carrier, String trackingNumber, Party deliverTo, Party sender, Party dispatchedFrom,
                              List<SlipLine> lines, List<Pack> packages, String receivedBy, Instant deliveredAt) {}

    // ── dispatch manifest ─────────────────────────────────────────────────────

    public record ManifestLine(String sku, String description, String uom, BigDecimal qty, Care care) {}

    public record ManifestOrder(String orderReference, String client, String shipToName, String shipToAddress, int packages,
                                BigDecimal grossKg, List<ManifestLine> lines) {}

    public record Manifest(String number, String status, String carrier, String vehicle, String driver, String notes, String site,
                           Instant createdAt, Instant dispatchedAt, List<ManifestOrder> orders) {}

    // ── stock statement ───────────────────────────────────────────────────────

    public record StockLine(String sku, String description, String uom, String warehouse, String location, String lotNumber,
                            LocalDate expiry, String status, BigDecimal onHand, BigDecimal allocated) {}

    public record StockStatement(Party client, LocalDate asAt, String asAtTime, List<StockLine> lines) {}

    // ── package label ─────────────────────────────────────────────────────────

    public record LabelItem(String sku, BigDecimal qty) {}

    public record PackageLabel(String orderReference, int packageNo, int packageCount, String type, BigDecimal grossKg, Integer lengthMm,
                               Integer widthMm, Integer heightMm, String shipToName, String shipToAddress, String sender,
                               String fromName, String fromAddress, String fromPhone, String carrier, String trackingNumber,
                               Care care, List<LabelItem> items) {}
}
