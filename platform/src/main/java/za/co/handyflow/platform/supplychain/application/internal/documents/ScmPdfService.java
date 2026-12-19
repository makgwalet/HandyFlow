package za.co.handyflow.platform.supplychain.application.internal.documents;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.supplychain.domain.model.*;
import za.co.handyflow.platform.supplychain.domain.repository.ScPoLineRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScPurchaseOrderRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockLocationRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Prints the Supply Chain PDFs (purchase order, goods received note, remittance advice) on the shared HTML renderer
 * ({@code documents/scm-document.html}, OpenHTMLtoPDF). Replaces the OpenPDF generators ScPoPdfGenerator,
 * ScGrnPdfGenerator and ScRemittanceAdvicePdfGenerator.
 *
 * <p>Callers ({@code ScmService}) load the record and check it belongs to the tenant; this class reads only the
 * related rows it needs, always scoped to the same tenant, copies them into {@link ScmDocModels} and hands the page
 * built by {@link ScmDocuments} to the renderer.
 */
@Service
@RequiredArgsConstructor
public class ScmPdfService {

    static final String TEMPLATE = "scm-document";
    private static final DateTimeFormatter ISSUED = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);

    private final ScPoLineRepository        poLineRepo;
    private final ScPurchaseOrderRepository poRepo;
    private final ScStockLocationRepository locationRepo;
    private final ScmLetterhead             letterhead;
    private final DocumentRenderer          renderer;
    private final Clock                     clock = Clock.system(ScmDocuments.SAST);

    /** A rendered document and the file name to download or attach it as. */
    public record PdfFile(byte[] bytes, String fileName) {
        /** {@code attachment; filename="…"; filename*=UTF-8''…} so accented supplier names survive. */
        public String contentDisposition() {
            return ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString();
        }
    }

    // ── Purchase order ────────────────────────────────────────────────────────

    public PdfFile purchaseOrder(TenantId tenantId, ScPurchaseOrder po, ScSupplier supplier) {
        UUID tid = tenantId.getValue();
        List<ScmDocModels.PoLine> lines = poLineRepo.findByPurchaseOrderId(po.getId()).stream()
                .filter(l -> tid.equals(l.getTenantId()))
                .map(l -> new ScmDocModels.PoLine(l.getItemName(), l.getSupplierSku(), l.getQtyOrdered(), l.getUnitCost(),
                        l.getVatRate(), l.getVatAmount(), l.getLineTotal(), l.getExpectedDelivery(), l.getNotes()))
                .toList();

        ScmDocModels.PurchaseOrder model = new ScmDocModels.PurchaseOrder(
                po.getOrderNumber(), po.getRevisionNumber(), po.getStatus() == null ? null : po.getStatus().name(),
                po.getOrderDate(), po.getRequiredByDate() != null ? po.getRequiredByDate() : po.getExpectedDelivery(),
                po.getCurrency(), supplier.getPaymentTermsDays(),
                po.getProjectRef(), po.getSupplierReference(),
                supplierParty("Supplier", supplier, true), deliverTo(tid, po),
                lines, po.getSubtotal(), po.getVatAmount(), po.getTotalAmount(),
                po.getNotes(), po.getTerms(),
                po.getApprovedByName(), po.getApprovedAt(), po.getCreatedByName(), po.getCancelledAt());

        var lh = letterhead.forTenant(tenantId);
        String html = ScmDocuments.purchaseOrder(lh.brand(), lh.company(), model, now());
        String ref = ScmDocuments.poReference(po.getOrderNumber(), po.getRevisionNumber());
        return new PdfFile(print(html), fileName(ref + " " + supplier.getName()));
    }

    private ScmDocModels.Party deliverTo(UUID tid, ScPurchaseOrder po) {
        List<String> lines = new ArrayList<>();
        String name = null;
        if (po.getDeliverToLocation() != null) {
            ScStockLocation loc = locationRepo.findActiveByTenantIdAndId(tid, po.getDeliverToLocation()).orElse(null);
            if (loc != null) {
                name = loc.getName();
                addAddress(lines, loc.getAddress());
            }
        }
        String typed = po.getDeliverToAddress();
        if (!ScmDocKit.blank(typed)) {
            if (name == null) {                       // no location: the typed address is the whole panel
                name = firstLine(typed);
                addAddress(lines, rest(typed));
            } else if (lines.isEmpty()) {             // location without an address on file: use the typed one
                addAddress(lines, typed);
            }
        }
        if (name == null) {
            name = "To be confirmed";
            lines.add("We will confirm the delivery address before you dispatch.");
        }
        return new ScmDocModels.Party("Deliver to", name, lines);
    }

    // ── Goods received note ───────────────────────────────────────────────────

    public PdfFile goodsReceipt(TenantId tenantId, ScGoodsReceipt gr, List<ScGrLine> grLines, ScSupplier supplier) {
        UUID tid = tenantId.getValue();
        ScPurchaseOrder po = gr.getPurchaseOrderId() == null ? null
                : poRepo.findByTenantIdAndId(tid, gr.getPurchaseOrderId()).orElse(null);
        Map<UUID, ScPoLine> poLines = new HashMap<>();
        if (po != null) {
            for (ScPoLine l : poLineRepo.findByPurchaseOrderId(po.getId())) {
                if (tid.equals(l.getTenantId())) poLines.put(l.getId(), l);
            }
        }

        List<ScmDocModels.GrnLine> lines = grLines.stream()
                .filter(l -> tid.equals(l.getTenantId()))
                .map(l -> {
                    ScPoLine pl = l.getPoLineId() == null ? null : poLines.get(l.getPoLineId());
                    BigDecimal due = pl == null ? null
                            : nz(pl.getQtyOrdered()).subtract(nz(pl.getQtyReceived()));
                    return new ScmDocModels.GrnLine(l.getItemName(), l.getQtyOrdered(), l.getQtyReceived(), l.getQtyRejected(),
                            l.getRejectionReason(), l.getCondition(), l.getUnitCost(), l.getLotNumber(), l.getExpiryDate(),
                            l.getSerialNumbers(), due);
                })
                .toList();

        String locationName = null;
        List<String> locationLines = new ArrayList<>();
        if (gr.getReceivedTo() != null) {
            ScStockLocation loc = locationRepo.findActiveByTenantIdAndId(tid, gr.getReceivedTo()).orElse(null);
            if (loc != null) {
                locationName = loc.getName();
                addAddress(locationLines, loc.getAddress());
            }
        }

        ScmDocModels.GoodsReceipt model = new ScmDocModels.GoodsReceipt(
                gr.getReceiptNumber(), gr.getStatus(), gr.getReceivedDate(), po == null ? null : po.getOrderNumber(),
                gr.getDeliveryNoteRef(), gr.getReceivedByName(), po == null ? "ZAR" : po.getCurrency(),
                supplierParty("Supplier", supplier, false),
                new ScmDocModels.Party("Received at", locationName == null ? "Not recorded" : locationName, locationLines),
                lines, gr.getNotes(), gr.getPostedAt(), gr.getReversedAt(), gr.getReversalReason());

        var lh = letterhead.forTenant(tenantId);
        String html = ScmDocuments.goodsReceipt(lh.brand(), lh.company(), model, now());
        return new PdfFile(print(html), fileName(gr.getReceiptNumber() + " " + supplier.getName()));
    }

    // ── Remittance advice ─────────────────────────────────────────────────────

    public PdfFile remittance(TenantId tenantId, ScSupplierInvoice inv, ScSupplier supplier) {
        UUID tid = tenantId.getValue();
        String poNumber = inv.getPurchaseOrderId() == null ? null
                : poRepo.findByTenantIdAndId(tid, inv.getPurchaseOrderId()).map(ScPurchaseOrder::getOrderNumber).orElse(null);
        String bank = ScmDocKit.blank(supplier.getBankAccountMasked()) ? null
                : ScmLetterhead.join(" ", supplier.getBankName(), supplier.getBankAccountMasked());

        ScmDocModels.Remittance model = new ScmDocModels.Remittance(
                inv.getPaymentReference(),
                inv.getPaidAt() == null ? null : inv.getPaidAt().atZone(ScmDocuments.SAST).toLocalDate(),
                inv.getCurrency(), supplierParty("Paid to", supplier, false), bank,
                List.of(new ScmDocModels.RemittanceLine(inv.getSupplierInvoiceRef(), inv.getInvoiceNumber(), inv.getInvoiceDate(),
                        poNumber, inv.getDueDate(), inv.getTotalAmount(), inv.getTotalAmount())));

        var lh = letterhead.forTenant(tenantId);
        String html = ScmDocuments.remittance(lh.brand(), lh.company(), model, now());
        String ref = ScmDocKit.blank(inv.getPaymentReference()) ? inv.getInvoiceNumber() : inv.getPaymentReference();
        return new PdfFile(print(html), fileName("Remittance " + ref + " " + supplier.getName()));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    static ScmDocModels.Party supplierParty(String label, ScSupplier s, boolean withContact) {
        List<String> lines = new ArrayList<>();
        if (!ScmDocKit.blank(s.getStreet())) lines.add(s.getStreet().trim());
        String area = ScmLetterhead.join(", ", s.getSuburb(), s.getCity());
        if (!area.isEmpty()) lines.add(area);
        String region = ScmLetterhead.join(" ", s.getProvince(), s.getPostalCode());
        if (!region.isEmpty()) lines.add(region);
        if (withContact && !ScmDocKit.blank(s.getContactName())) lines.add("Attention: " + s.getContactName().trim());
        String contact = ScmLetterhead.join(" · ", s.getContactPhone(), s.getContactEmail());
        if (!contact.isEmpty()) lines.add(contact);
        String reg = ScmLetterhead.join(" · ",
                ScmDocKit.blank(s.getVatNumber()) ? null : "VAT " + s.getVatNumber().trim(),
                ScmDocKit.blank(s.getRegistrationNumber()) ? null : "Reg " + s.getRegistrationNumber().trim());
        if (!reg.isEmpty()) lines.add(reg);
        return new ScmDocModels.Party(label, s.getName(), lines);
    }

    /** A free-text address split into lines on newlines (or kept as one line). */
    static void addAddress(List<String> into, String address) {
        if (ScmDocKit.blank(address)) return;
        for (String l : address.split("\\r?\\n")) if (!l.isBlank()) into.add(l.trim());
    }

    private static String firstLine(String s) { return s.trim().split("\\r?\\n")[0].trim(); }

    private static String rest(String s) {
        String t = s.trim();
        int i = t.indexOf('\n');
        return i < 0 ? "" : t.substring(i + 1);
    }

    /** A safe download name: letters, digits, spaces, dots, dashes and underscores only. */
    static String fileName(String base) {
        String clean = base == null ? "document" : base.replaceAll("[^\\p{L}\\p{N} ._-]", "").replaceAll("\\s+", " ").trim();
        if (clean.length() > 80) clean = clean.substring(0, 80).trim();
        return (clean.isEmpty() ? "document" : clean) + ".pdf";
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private String now() { return ISSUED.format(ZonedDateTime.now(clock)); }

    private byte[] print(String html) { return renderer.pdf(TEMPLATE, Map.of("html", html)); }
}
