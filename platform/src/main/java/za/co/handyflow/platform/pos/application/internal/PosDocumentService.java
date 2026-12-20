package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.pos.application.internal.PosDocuments.*;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.ZReportResponse;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * POS-4: PDFs for a sale (till slip, receipt or tax invoice), a refund (credit note or credit slip) and a shift's Z-report.
 * Which document it is follows the business's VAT status and the amount ({@link PosTaxDocRules}). Reads only; it does not
 * count as a receipt print.
 */
@Service
@RequiredArgsConstructor
public class PosDocumentService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH).withZone(SAST);
    static final String TEMPLATE = "pos-document";

    private final PosTransactionRepository transactionRepo;
    private final PosTransactionItemRepository itemRepo;
    private final PosService posService;
    private final TenantFacade tenants;
    private final DocumentRenderer renderer;

    private record Letterhead(DocumentBranding brand, Business business, boolean vatRegistered) {}

    private Letterhead letterhead(TenantId t) {
        TenantDetails d = tenants.findTenantDetails(t).orElse(null);
        DocumentBranding brand = DocumentBranding.of(d == null ? null : d.companyName(), tenants.findBrandColor(t).orElse(null),
                d == null ? null : d.logoUrl(), null, false);
        List<String> lines = new ArrayList<>();
        String vat = null;
        if (d != null) {
            Map<String, String> a = d.address();
            if (a != null) {
                if (has(a.get("street"))) lines.add(a.get("street").trim());
                String rest = String.join(", ", Arrays.stream(new String[]{a.get("suburb"), a.get("city"), a.get("postalCode")}).filter(PosDocumentService::has).map(String::trim).toList());
                if (!rest.isEmpty()) lines.add(rest);
            }
            if (has(d.phone())) lines.add(d.phone().trim());
            vat = has(d.vatNumber()) ? d.vatNumber().trim() : null;
        }
        return new Letterhead(brand, new Business(brand.companyName(), lines, vat), vat != null);
    }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    /**
     * The document for a sale or refund. {@code format} is A4 or SLIP. The buyer's details are typed when printing (a customer
     * record does not carry them yet); they are used on the page and not stored.
     */
    @Transactional(readOnly = true)
    public byte[] transaction(TenantId t, UUID id, String format, String buyerName, String buyerAddress, String buyerVat) {
        return transactionDoc(t, id, format, buyerName, buyerAddress, buyerVat).pdf();
    }

    /** A made document: the PDF, what it is called (Tax invoice, Credit note ...) and its number, for the email. */
    public record Made(byte[] pdf, String title, String number) {}

    @Transactional(readOnly = true)
    public Made transactionDoc(TenantId t, UUID id, String format, String buyerName, String buyerAddress, String buyerVat) {
        PosTransaction txn = transactionRepo.findByIdAndTenantId(id, t).orElseThrow(() -> new NotFoundException("Transaction not found"));
        List<PosTransactionItem> items = itemRepo.findByTransactionId(id);
        Letterhead lh = letterhead(t);
        boolean refund = txn.getOriginalTransactionId() != null;
        PosTaxDocRules.Kind kind = PosTaxDocRules.kind(lh.vatRegistered(), refund, txn.getTotalAmount());
        String origNo = null, origWhen = null;
        if (refund) {
            PosTransaction o = transactionRepo.findByIdAndTenantId(txn.getOriginalTransactionId(), t).orElse(null);
            if (o != null) { origNo = o.getTransactionNumber(); origWhen = o.getCreatedAt() == null ? null : STAMP.format(o.getCreatedAt()); }
        }
        String who = has(buyerName) ? buyerName.trim() : txn.getCustomerName();
        Buyer buyer = new Buyer(who, has(buyerAddress) ? buyerAddress.trim() : null, has(buyerVat) ? buyerVat.trim() : null);
        List<Line> lines = items.stream().map(i -> new Line(i.getItemName(), i.getSku(), i.getQty(), i.getUnitPrice(), i.getDiscountPct(), i.getVatRate(), i.getLineTotal())).toList();
        Doc doc = new Doc(kind, txn.getTransactionNumber(), txn.getCreatedAt() == null ? "" : STAMP.format(txn.getCreatedAt()), txn.getServedByName(),
                buyer.any() ? buyer : null, lines, txn.getDiscountAmount(), txn.getVatAmount(), txn.getTotalAmount(), txn.getPaymentMethod(),
                txn.getAmountTendered(), txn.getChangeGiven(), origNo, origWhen, txn.getRefundReason());
        return new Made(print(PosDocuments.document(lh.brand(), lh.business(), doc, "SLIP".equals(PosTaxDocRules.format(format)))), kind.title, txn.getTransactionNumber());
    }

    /** The end-of-shift Z-report as a PDF. */
    @Transactional(readOnly = true)
    public byte[] zReport(TenantId t, UUID sessionId, String format) {
        return zReportDoc(t, sessionId, format).pdf();
    }

    @Transactional(readOnly = true)
    public Made zReportDoc(TenantId t, UUID sessionId, String format) {
        ZReportResponse r = posService.getZReport(t, sessionId);
        Letterhead lh = letterhead(t);
        List<Tender> tenders = r.byPaymentMethod() == null ? List.of()
                : r.byPaymentMethod().stream().map(p -> new Tender(p.paymentMethod(), p.count(), p.totalAmount())).toList();
        Z z = new Z(r.sessionNumber(), r.reportDate(), r.openedByName(), r.closedByName(), stamp(r.openedAt()), stamp(r.closedAt()),
                r.grossSales(), r.totalVat(), r.totalDiscount(), r.netSales(), r.transactionCount(), r.refundCount(), r.totalRefunds(),
                r.openingFloat(), r.expectedCash(), r.closingFloat(), r.cashVariance(), tenders);
        return new Made(print(PosDocuments.zReport(lh.brand(), lh.business(), z, "SLIP".equals(PosTaxDocRules.format(format)))), "Z-report", r.sessionNumber());
    }

    private static String stamp(Instant i) { return i == null ? null : STAMP.format(i); }

    private byte[] print(String html) { return renderer.pdf(TEMPLATE, Map.of("html", html)); }
}
