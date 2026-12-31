package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocumentReader;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocuments;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseLetterhead;
import za.co.handyflow.platform.warehousing.domain.model.WhseBillingInvoice;
import za.co.handyflow.platform.warehousing.domain.model.WhseClient;
import za.co.handyflow.platform.warehousing.domain.model.WhseOutboundOrder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Prints the Warehousing PDFs (client invoice, packing slip, dispatch manifest, stock statement, package label) on the
 * shared HTML renderer ({@code documents/whse-document.html}, OpenHTMLtoPDF) in the operator's own logo and colour.
 *
 * <p>Callers load the main record and so check it belongs to the tenant; {@link WhseDocumentReader} reads the related rows
 * for the same tenant, and {@link WhseDocuments} builds the page.
 */
@Service
@RequiredArgsConstructor
public class WhsePdfService {

    static final String TEMPLATE = "whse-document";
    private static final DateTimeFormatter ISSUED = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private final WhseLetterhead     letterhead;
    private final WhseDocumentReader reader;
    private final DocumentRenderer   renderer;

    @Value("${handyflow.warehousing.billing-zone:Africa/Johannesburg}")
    private String zone = "Africa/Johannesburg";

    /** A rendered document and the file name to download it as. */
    public record PdfFile(byte[] bytes, String fileName) {
        /** {@code attachment; filename="…"; filename*=UTF-8''…}, so a client's name can never break the header. */
        public String contentDisposition() {
            return ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString();
        }
    }

    // ── client invoice ────────────────────────────────────────────────────────

    /**
     * The charges on the invoice. A contract-minimum top-up and pallet/bin position fees are part of the stored storage
     * fee, so they are split out as their own lines; the lines always add up to the invoice's subtotal.
     */
    static List<WhseDocModels.SummaryLine> chargeLines(WhseBillingInvoice inv) {
        BigDecimal topUp = nz(inv.getStorageMinimumTopup()), positionFees = nz(inv.getStorageLocationFees());
        List<WhseDocModels.SummaryLine> lines = new ArrayList<>();
        String s = without(inv.getStorageVatType());
        if (topUp.signum() > 0 || positionFees.signum() > 0) {
            lines.add(new WhseDocModels.SummaryLine("Storage of goods held" + s, goodsStorage(inv)));
            if (positionFees.signum() > 0) lines.add(new WhseDocModels.SummaryLine("Pallet and bin position fees" + s, positionFees));
            if (topUp.signum() > 0) lines.add(new WhseDocModels.SummaryLine("Storage minimum charge top-up" + s, topUp));
        } else {
            lines.add(new WhseDocModels.SummaryLine("Storage" + s, nz(inv.getStorageFee())));
        }
        lines.add(new WhseDocModels.SummaryLine("Handling" + without(inv.getHandlingVatType()), nz(inv.getHandlingFee())));
        return lines;
    }

    /** Said behind a charge that carries no VAT on an invoice of a registered company. */
    private static String without(String type) { return "ZERO_RATED".equals(type) ? " (zero-rated)" : "EXEMPT".equals(type) ? " (exempt from VAT)" : ""; }

    private static BigDecimal goodsStorage(WhseBillingInvoice inv) {
        return nz(inv.getStorageFee()).subtract(nz(inv.getStorageMinimumTopup())).subtract(nz(inv.getStorageLocationFees()));
    }

    public PdfFile invoice(TenantId tenantId, WhseClient client, WhseBillingInvoice inv, List<WhseActivityBillingService.ChargeRow> activityCharges) {
        var lh = letterhead.forTenant(tenantId);
        List<WhseDocModels.HandlingLine> handling = new ArrayList<>();
        String note = handlingLines(inv, activityCharges, handling);

        List<String> to = new ArrayList<>(lines(client.getAddress()));
        if (notBlank(client.getRegistrationNumber())) to.add("Reg " + client.getRegistrationNumber().trim());
        // Storage is charged for the days after the previous invoice's last day, so the first day billed is the day after periodStart.
        LocalDate firstDay = inv.getPeriodStart() == null ? null : inv.getPeriodStart().plusDays(1);
        var model = new WhseDocModels.Invoice(inv.getInvoiceNumber(), inv.getStatus(), inv.getInvoiceDate(), inv.getDueDate(), firstDay, inv.getPeriodEnd(),
                lh.site(), new WhseDocModels.Party("Billed to", client.getTradingName(), to),
                null,   // the client record has no VAT number yet; the page prints one as soon as it is passed here
                chargeLines(inv), inv.getSubtotal(), inv.getVatAmount(), inv.getTotal(), inv.getAmountPaid(),
                goodsStorage(inv), nz(inv.getStorageLocationFees()),
                reader.storage(tenantId, inv.getId()), reader.positions(tenantId, inv.getId()), handling, note,
                nz(inv.getStorageMinimumTopup()).signum() > 0, inv.getVatType(), inv.getVatRate());
        return print(WhseDocuments.invoice(lh.brand(), lh.company(), model, now().toLocalDate(), issued()), "Invoice " + inv.getInvoiceNumber());
    }

    /** Adds the frozen handling charges to {@code out} and returns the note to print when they do not add up to the invoice's handling fee. */
    static String handlingLines(WhseBillingInvoice inv, List<WhseActivityBillingService.ChargeRow> activityCharges, List<WhseDocModels.HandlingLine> out) {
        if (activityCharges == null || activityCharges.isEmpty()) return null;
        List<WhseInvoiceChargeRules.Charge> charges = activityCharges.stream()
                .map(c -> new WhseInvoiceChargeRules.Charge(c.eventDate(), c.eventType(), c.description(), c.quantity(), c.unitPrice(), c.amount())).toList();
        for (WhseInvoiceChargeRules.Row r : WhseInvoiceChargeRules.rows(charges)) {
            out.add(new WhseDocModels.HandlingLine(r.date(), r.description(), grouped(r.quantity()), grouped(r.unitPrice()), grouped(r.amount())));
        }
        out.add(WhseDocModels.HandlingLine.total(grouped(WhseInvoiceChargeRules.total(charges).toPlainString())));
        return WhseInvoiceChargeRules.mismatchNote(charges, inv.getHandlingFee());
    }

    /** The same number with its thousands grouped; its decimals are kept as they are. */
    private static String grouped(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        BigDecimal n = new BigDecimal(plain);
        return DocumentFormat.number(n, Math.max(0, n.scale()));
    }

    // ── packing slip ──────────────────────────────────────────────────────────

    public PdfFile packingSlip(TenantId tenantId, WhseClient client, WhseOutboundOrder order) {
        var lh = letterhead.forTenant(tenantId);
        var extra = reader.order(tenantId, order.getId());
        LocalDate ordered = order.getCreatedAt() == null ? null : order.getCreatedAt().atZone(zoneId()).toLocalDate();
        List<String> sender = new ArrayList<>();
        if (notBlank(client.getContactPhone())) sender.add(client.getContactPhone().trim());
        if (notBlank(client.getContactEmail())) sender.add(client.getContactEmail().trim());
        var model = new WhseDocModels.PackingSlip(order.getOrderReference(), order.getStatus(), ordered, order.getRequestedShipDate(), order.getShippedDate(),
                order.getCarrier(), order.getTrackingNumber(),
                new WhseDocModels.Party("Deliver to", order.getShipToName(), lines(order.getShipToAddress())),
                new WhseDocModels.Party("Sender", client.getTradingName(), sender),
                from("Dispatched from", lh, extra.warehouse(), extra.warehouseAddress()),
                reader.slipLines(tenantId, order.getId()), reader.packages(tenantId, order.getId()), extra.receivedBy(), extra.deliveredAt());
        return print(WhseDocuments.packingSlip(lh.brand(), lh.company(), model, zoneId(), issued()),
                "Packing slip " + (notBlank(order.getOrderReference()) ? order.getOrderReference() : ""));
    }

    private static WhseDocModels.Party from(String label, WhseLetterhead.Letterhead lh, String warehouse, String address) {
        List<String> at = lines(address);
        return new WhseDocModels.Party(label, notBlank(warehouse) ? warehouse : lh.company().name(), at.isEmpty() ? lh.company().lines() : at);
    }

    // ── dispatch manifest ─────────────────────────────────────────────────────

    public PdfFile manifest(TenantId tenantId, WhseDispatchService.ManifestDetail detail) {
        var lh = letterhead.forTenant(tenantId);
        WhseDispatchService.ManifestRow m = detail.manifest();
        Map<UUID, WhseDocumentReader.Load> loads = reader.loads(tenantId, m.id());
        Map<UUID, List<WhseDocModels.ManifestLine>> lines = reader.manifestLines(tenantId, m.id());
        List<WhseDocModels.ManifestOrder> orders = detail.orders().stream().map(o -> {
            var load = loads.getOrDefault(o.orderId(), new WhseDocumentReader.Load(0, null, null));
            return new WhseDocModels.ManifestOrder(o.orderReference(), o.clientName(), o.shipToName(), o.shipToAddress(), load.packages(), load.grossKg(),
                    lines.getOrDefault(o.orderId(), List.of()));
        }).toList();
        String site = String.join(", ", loads.values().stream().map(WhseDocumentReader.Load::warehouse).filter(WhsePdfService::notBlank).distinct().sorted().toList());
        var model = new WhseDocModels.Manifest(m.manifestNumber(), m.status(), m.carrier(), m.vehicleRegistration(), m.driverName(), m.notes(),
                site.isEmpty() ? lh.site() : site, m.createdAt(), m.dispatchedAt(), orders);
        return print(WhseDocuments.manifest(lh.brand(), lh.company(), model, zoneId(), issued()), "Dispatch manifest " + m.manifestNumber());
    }

    // ── stock statement ───────────────────────────────────────────────────────

    public PdfFile stockStatement(TenantId tenantId, WhseClient client) {
        var lh = letterhead.forTenant(tenantId);
        ZonedDateTime now = now();
        var model = new WhseDocModels.StockStatement(new WhseDocModels.Party("Stock owner", client.getTradingName(), lines(client.getAddress())),
                now.toLocalDate(), CLOCK.format(now), reader.stock(tenantId, client.getId()));
        return print(WhseDocuments.stockStatement(lh.brand(), lh.company(), model, issued()),
                "Stock statement " + client.getTradingName() + " " + now.toLocalDate());
    }

    // ── package label ─────────────────────────────────────────────────────────

    public PdfFile packageLabel(TenantId tenantId, WhsePackingService.LabelData d) {
        var lh = letterhead.forTenant(tenantId);
        var extra = reader.label(tenantId, d.packageId());
        var from = from("From", lh, extra.warehouse(), extra.warehouseAddress());
        // Contact details have their own line on the label, so only the address is taken from the letterhead.
        String fromAddress = String.join("\n", from.lines().stream().filter(l -> !l.contains("@") && !l.equals(lh.company().phone())).toList());
        var model = new WhseDocModels.PackageLabel(d.orderReference(), d.packageNo(), d.packageCount(), d.type(), d.grossKg(), d.lengthMm(), d.widthMm(), d.heightMm(),
                d.shipToName(), d.shipToAddress(), d.clientName(), lh.company().name(), fromAddress, lh.company().phone(), extra.carrier(), extra.trackingNumber(),
                extra.care(), d.items().stream().map(i -> new WhseDocModels.LabelItem(i.sku(), i.qty())).toList());
        return print(WhseDocuments.packageLabel(model), "Label " + (notBlank(d.orderReference()) ? d.orderReference() : "order") + "-P" + d.packageNo());
    }

    // ── shared ────────────────────────────────────────────────────────────────

    private PdfFile print(String html, String name) {
        return new PdfFile(renderer.pdf(TEMPLATE, Map.of("html", html)), fileName(name));
    }

    /** Letters, digits, spaces and {@code . _ -} only, so the name is safe on any computer. */
    static String fileName(String base) {
        String clean = base == null ? "" : base.replaceAll("[/\\\\]", "-").replaceAll("[^\\p{L}\\p{N} ._-]", "").replaceAll("\\s+", " ").trim();
        if (clean.length() > 80) clean = clean.substring(0, 80).trim();
        return (clean.isEmpty() ? "document" : clean) + ".pdf";
    }

    private static List<String> lines(String text) {
        return text == null ? List.of() : text.lines().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private ZoneId zoneId() { return ZoneId.of(zone); }

    private ZonedDateTime now() { return ZonedDateTime.now(zoneId()); }

    private String issued() { return ISSUED.format(now()); }
}
