package za.co.handyflow.platform.supplychain.application.internal.documents;

import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocKit.Chip;
import za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocKit.Sum;
import za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocKit.Tone;
import za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocModels.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocKit.*;

/**
 * The three Supply Chain documents, built as complete HTML pages for the shared renderer:
 *
 * <ul>
 *   <li><b>Purchase order</b> — what the supplier receives. Letterhead, supplier / deliver-to / invoice-to panels,
 *       lines with the supplier's own codes, VAT per rate, the order's currency, standard conditions, an electronic
 *       approval stamp and a box for the supplier's acceptance. Never shows internal notes or raw status words; a
 *       draft, unapproved or cancelled order carries a watermark so it can't be mistaken for a live order.</li>
 *   <li><b>Goods received note</b> — what was counted at the dock against the order: delivered, rejected and accepted
 *       quantities, condition, lot, expiry and serials, what is still due, rejected goods and a reversal panel, then
 *       delivered-by / received-by / checked-by sign-offs.</li>
 *   <li><b>Remittance advice</b> — what was paid, when, under which reference and into which account (masked), with
 *       the invoices the payment settles.</li>
 * </ul>
 *
 * Pure Java: no Spring, no JPA. Money is written in the document's own currency (R for rand, "USD 1 234.50" otherwise).
 */
public final class ScmDocuments {

    private ScmDocuments() {}

    static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);

    static String stamp(Instant i) { return i == null ? "" : STAMP.format(i.atZone(SAST)); }

    static String day(Instant i) { return i == null ? "" : DocumentFormat.shortDate(i.atZone(SAST).toLocalDate()); }

    private static String money(BigDecimal v) { return DocumentFormat.money(v); }

    private static String qty(BigDecimal v) { return DocumentFormat.qty(v); }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static boolean foreign(String currency) { return !blank(currency) && !"ZAR".equalsIgnoreCase(currency.trim()); }

    // ══ Purchase order ════════════════════════════════════════════════════════

    /** The watermark a purchase order carries in this status, or null for a live order. */
    static String poWatermark(String status) {
        if (status == null) return null;
        return switch (status) {
            case "DRAFT" -> "DRAFT";
            case "PENDING_APPROVAL" -> "NOT APPROVED";
            case "CANCELLED" -> "CANCELLED";
            default -> null;
        };
    }

    /** The order number with its revision, as printed and used in the file name: "PO-00042" or "PO-00042 rev 2". */
    public static String poReference(String number, int revision) {
        return revision > 1 ? number + " rev " + revision : number;
    }

    public static String purchaseOrder(DocumentBranding brand, Company co, PurchaseOrder po, String issued) {
        return DocumentFormat.inCurrency(po.currency(), () -> buildPurchaseOrder(brand, co, po, issued));
    }

    private static String buildPurchaseOrder(DocumentBranding brand, Company co, PurchaseOrder po, String issued) {
        String ref = poReference(po.number(), po.revision());
        String watermark = poWatermark(po.status());
        StringBuilder b = new StringBuilder(24000);

        b.append(letterhead(brand, co));

        List<Chip> chips = new ArrayList<>();
        if (po.revision() > 1) chips.add(new Chip("Amended · revision " + po.revision(), Tone.INFO));
        if ("DRAFT".equals(po.status())) chips.add(new Chip("Draft · not an order", Tone.WARN));
        if ("PENDING_APPROVAL".equals(po.status())) chips.add(new Chip("Awaiting approval", Tone.WARN));
        if ("CANCELLED".equals(po.status())) chips.add(new Chip("Cancelled", Tone.BAD));
        b.append(titleBlock("Official order", "Purchase order", ref, chips));

        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Order date", DocumentFormat.shortDate(po.orderDate())));
        facts.add(new Fact("Required by", DocumentFormat.shortDate(po.requiredBy())));
        facts.add(new Fact("Payment terms", paymentTerms(po.paymentTermsDays())));
        facts.add(new Fact("Currency", blank(po.currency()) ? "ZAR" : po.currency().trim().toUpperCase(Locale.ROOT)));
        if (!blank(po.ourReference())) facts.add(new Fact("Our reference", po.ourReference()));
        if (!blank(po.supplierReference())) facts.add(new Fact("Your reference", po.supplierReference()));
        b.append(facts(facts));

        if ("CANCELLED".equals(po.status())) {
            b.append(notice(Tone.BAD, "This order has been cancelled",
                    "<p>Please do not supply against " + esc(ref) + (po.cancelledAt() == null ? "" : " (cancelled " + esc(day(po.cancelledAt())) + ")")
                            + ". Contact us before delivering anything already prepared.</p>"));
        } else if (po.revision() > 1) {
            b.append(notice(Tone.INFO, "This revision replaces all earlier versions of " + po.number(),
                    "<p>Please supply against this revision and quote " + esc(po.number()) + " on your delivery note and invoice.</p>"));
        }

        Party invoiceTo = new Party("Invoice to", co.name(), invoiceLines(co, po.number()));
        b.append(parties(List.of(po.supplier(), po.deliverTo(), invoiceTo)));

        // lines
        b.append(section("01", "Order lines", po.lines().size() + (po.lines().size() == 1 ? " line" : " lines")));
        b.append("<table class=\"grid\"><thead><tr><th class=\"c\" style=\"width:5%\">#</th><th>Item</th>")
                .append("<th class=\"n\" style=\"width:9%\">Qty</th><th class=\"n\" style=\"width:15%\">Unit price</th>")
                .append("<th class=\"n\" style=\"width:8%\">VAT</th><th class=\"n\" style=\"width:17%\">Amount excl. VAT</th></tr></thead><tbody>");
        if (po.lines().isEmpty()) {
            b.append("<tr><td colspan=\"6\" class=\"none\">No lines on this order yet.</td></tr>");
        }
        int n = 1;
        for (PoLine l : po.lines()) {
            b.append("<tr").append(n % 2 == 0 ? " class=\"zebra\"" : "").append("><td class=\"c muted\">").append(n++).append("</td><td>")
                    .append("<div class=\"d\">").append(esc(orDash(l.item()))).append("</div>");
            List<String> sub = new ArrayList<>();
            if (!blank(l.supplierSku())) sub.add("Your code " + l.supplierSku().trim());
            if (l.expectedDelivery() != null && !l.expectedDelivery().equals(po.requiredBy()))
                sub.add("Deliver by " + DocumentFormat.shortDate(l.expectedDelivery()));
            if (!blank(l.notes())) sub.add(l.notes().trim());
            if (!sub.isEmpty()) b.append("<div class=\"s\">").append(esc(String.join(" · ", sub))).append("</div>");
            b.append("</td><td class=\"n\">").append(esc(qty(l.qty()))).append("</td>")
                    .append("<td class=\"n\">").append(esc(money(l.unitCost()))).append("</td>")
                    .append("<td class=\"n\">").append(esc(DocumentFormat.percent(nz(l.vatRate())))).append("</td>")
                    .append("<td class=\"n b\">").append(esc(money(l.lineTotal()))).append("</td></tr>");
        }
        b.append("</tbody></table>");

        // totals with VAT per rate
        List<Sum> sums = new ArrayList<>();
        sums.add(new Sum("Subtotal excl. VAT", money(po.subtotal()), false));
        Map<BigDecimal, BigDecimal> vatByRate = vatByRate(po.lines());
        if (vatByRate.size() <= 1) {
            String rate = vatByRate.isEmpty() ? "" : " " + DocumentFormat.percent(vatByRate.keySet().iterator().next());
            sums.add(new Sum("VAT" + rate, money(po.vatAmount()), false));
        } else {
            for (Map.Entry<BigDecimal, BigDecimal> e : vatByRate.entrySet())
                sums.add(new Sum("VAT " + DocumentFormat.percent(e.getKey()), money(e.getValue()), false));
        }
        sums.add(new Sum("Order total" + (foreign(po.currency()) ? " (" + po.currency().trim().toUpperCase(Locale.ROOT) + ")" : ""),
                money(po.total()), true));
        String left = "<div class=\"lbl\">Please note</div><div>Quote <span class=\"b\">" + esc(po.number())
                + "</span> on every delivery note, invoice and statement. Invoices without an order number may be returned unpaid.</div>"
                + (foreign(po.currency()) ? "<div style=\"margin-top:4pt\">All amounts are in " + esc(po.currency().trim().toUpperCase(Locale.ROOT)) + ".</div>" : "");
        b.append(totals(left, sums));

        int s = 2;
        if (!blank(po.notes())) {
            b.append(section(String.format("%02d", s++), "Notes to supplier", null)).append(prose(po.notes()));
        }
        if (!blank(po.terms())) {
            b.append(section(String.format("%02d", s++), "Special terms for this order", null)).append(prose(po.terms()));
        }

        b.append("<div class=\"keep\">").append(section(String.format("%02d", s), "Conditions of order", "Special terms above take precedence"));
        b.append(clauses(List.of(
                "This order is valid only once approved and issued by " + co.name() + ". Please confirm acceptance, prices and delivery date within two working days by return email, quoting the order number.",
                "Supply exactly the items, quantities and prices on this order. Do not substitute, part-ship or exceed quantities without our written agreement.",
                "Deliver to the address above during business hours with a delivery note quoting the order number. Goods are received subject to inspection; signing a delivery note does not accept latent defects.",
                "Goods that are damaged, incorrect or outside specification may be rejected and returned at the supplier's cost, and will be credited in full.",
                "Invoice once goods are delivered or services completed. Each invoice must be a valid tax invoice addressed to " + co.name() + (blank(co.taxLine()) ? "" : " (" + co.taxLine() + ")") + ".",
                "Payment is made " + paymentTermsSentence(po.paymentTermsDays()) + " into the bank account we hold on record for you. We never change banking details on the strength of an email; changes are confirmed with you directly."
        ))).append("</div>");

        // authorisation
        List<Signatory> sigs = new ArrayList<>();
        boolean approved = po.approvedAt() != null && !"DRAFT".equals(po.status()) && !"PENDING_APPROVAL".equals(po.status());
        sigs.add(new Signatory("Authorised for " + co.name(), approved ? po.approvedByName() : null,
                approved ? day(po.approvedAt()) : null,
                approved ? "Approved electronically " + stamp(po.approvedAt()) : null));
        sigs.add(new Signatory("Accepted by supplier", null, null, null));
        b.append(signatures("Authorisation and acceptance",
                "By signing, the supplier accepts this order on the conditions above.", sigs));

        String fp = fingerprint("PO", po.number(), po.revision(), po.status(), po.currency(), po.subtotal(), po.vatAmount(), po.total(),
                po.lines().stream().map(l -> l.item() + "|" + l.qty() + "|" + l.unitCost() + "|" + l.vatRate()).toList(),
                po.approvedAt());
        String footer = footer(co.footerLine(), "Purchase order " + ref, issued, fp);
        return page("Purchase order " + ref, brand, false, "Purchase order " + ref, footer, watermark, b.toString());
    }

    static String paymentTerms(Integer days) {
        if (days == null) return "As agreed";
        if (days <= 0) return "Cash on delivery";
        return days + " days";
    }

    static String paymentTermsSentence(Integer days) {
        if (days == null) return "on the terms agreed with you";
        if (days <= 0) return "on delivery";
        return "within " + days + " days of a valid invoice";
    }

    private static List<String> invoiceLines(Company co, String poNumber) {
        List<String> l = new ArrayList<>(co.lines());
        if (!blank(co.taxLine())) l.add(co.taxLine());
        l.add("Quote order " + poNumber);
        return l;
    }

    /** VAT summed per rate, rates ascending (0% before 15%). Lines without a rate count as 0%. */
    static Map<BigDecimal, BigDecimal> vatByRate(List<PoLine> lines) {
        Map<BigDecimal, BigDecimal> m = new TreeMap<>();
        for (PoLine l : lines) {
            BigDecimal rate = nz(l.vatRate()).stripTrailingZeros();
            m.merge(rate, nz(l.vatAmount()), BigDecimal::add);
        }
        return m;
    }

    // ══ Goods received note ═══════════════════════════════════════════════════

    static String grnWatermark(String status) {
        if (status == null) return null;
        return switch (status) {
            case "DRAFT" -> "DRAFT";
            case "REVERSED" -> "REVERSED";
            case "CANCELLED" -> "CANCELLED";
            default -> null;
        };
    }

    public static String goodsReceipt(DocumentBranding brand, Company co, GoodsReceipt gr, String issued) {
        return DocumentFormat.inCurrency(gr.currency(), () -> buildGoodsReceipt(brand, co, gr, issued));
    }

    private static String buildGoodsReceipt(DocumentBranding brand, Company co, GoodsReceipt gr, String issued) {
        StringBuilder b = new StringBuilder(20000);
        b.append(letterhead(brand, co));

        BigDecimal received = BigDecimal.ZERO, rejected = BigDecimal.ZERO, acceptedValue = BigDecimal.ZERO;
        int rejectedLines = 0;
        for (GrnLine l : gr.lines()) {
            received = received.add(nz(l.qtyReceived()));
            rejected = rejected.add(nz(l.qtyRejected()));
            BigDecimal accepted = nz(l.qtyReceived()).subtract(nz(l.qtyRejected()));
            acceptedValue = acceptedValue.add(accepted.multiply(nz(l.unitCost())));
            if (nz(l.qtyRejected()).signum() > 0) rejectedLines++;
        }

        List<Chip> chips = new ArrayList<>();
        switch (gr.status() == null ? "" : gr.status()) {
            case "POSTED" -> chips.add(new Chip("Posted to stock", Tone.OK));
            case "DRAFT" -> chips.add(new Chip("Draft · not posted", Tone.WARN));
            case "REVERSED" -> chips.add(new Chip("Reversed", Tone.BAD));
            case "CANCELLED" -> chips.add(new Chip("Cancelled", Tone.BAD));
            default -> { }
        }
        if (rejectedLines > 0) chips.add(new Chip(rejectedLines + (rejectedLines == 1 ? " line" : " lines") + " with rejections", Tone.WARN));
        b.append(titleBlock("Receiving record", "Goods received note", gr.number(), chips));

        b.append(facts(List.of(
                new Fact("Received on", DocumentFormat.shortDate(gr.receivedDate())),
                new Fact("Purchase order", gr.poNumber()),
                new Fact("Supplier delivery note", gr.deliveryNoteRef()),
                new Fact("Received by", gr.receivedByName()))));

        if ("REVERSED".equals(gr.status())) {
            b.append(notice(Tone.BAD, "This receipt was reversed" + (gr.reversedAt() == null ? "" : " on " + day(gr.reversedAt())),
                    "<p>The stock it added has been taken off again and the order quantities restored."
                            + (blank(gr.reversalReason()) ? "" : " Reason: " + esc(gr.reversalReason().trim()) + ".") + "</p>"));
        }

        Party orderedBy = new Party("Ordered by", co.name(), co.lines());
        b.append(parties(List.of(gr.supplier(), gr.receivedAt(), orderedBy)));

        b.append(tiles(List.of(
                new Tile("Lines", String.valueOf(gr.lines().size()), null, Tone.NEUTRAL),
                new Tile("Units delivered", qty(received), null, Tone.INFO),
                new Tile("Units rejected", qty(rejected), rejected.signum() > 0 ? "See rejected goods" : "None", rejected.signum() > 0 ? Tone.BAD : Tone.OK),
                new Tile("Accepted value", money(acceptedValue), "Excl. VAT, at order prices", Tone.NEUTRAL))));

        b.append(section("01", "Items received", "Still due = open on the order when printed"));
        b.append("<table class=\"grid\"><thead><tr><th class=\"c\" style=\"width:4%\">#</th><th>Item</th>")
                .append("<th class=\"n\" style=\"width:9%\">Ordered</th><th class=\"n\" style=\"width:9%\">Delivered</th>")
                .append("<th class=\"n\" style=\"width:9%\">Rejected</th><th class=\"n\" style=\"width:9%\">Accepted</th>")
                .append("<th style=\"width:11%\">Condition</th><th class=\"n\" style=\"width:9%\">Still due</th></tr></thead><tbody>");
        if (gr.lines().isEmpty()) b.append("<tr><td colspan=\"8\" class=\"none\">No items on this receipt.</td></tr>");
        int n = 1;
        for (GrnLine l : gr.lines()) {
            boolean rej = nz(l.qtyRejected()).signum() > 0;
            BigDecimal accepted = nz(l.qtyReceived()).subtract(nz(l.qtyRejected()));
            b.append("<tr").append(rej ? " class=\"rej\"" : "").append("><td class=\"c muted\">").append(n++).append("</td><td><div class=\"d\">")
                    .append(esc(orDash(l.item()))).append("</div>");
            List<String> sub = new ArrayList<>();
            if (!blank(l.lotNumber())) sub.add("Lot " + l.lotNumber().trim());
            if (l.expiryDate() != null) sub.add("Expires " + DocumentFormat.shortDate(l.expiryDate()));
            if (!blank(l.serialNumbers())) sub.add("Serials " + l.serialNumbers().trim());
            if (!sub.isEmpty()) b.append("<div class=\"s\">").append(esc(String.join(" · ", sub))).append("</div>");
            b.append("</td><td class=\"n\">").append(esc(qty(l.qtyOrdered()))).append("</td>")
                    .append("<td class=\"n\">").append(esc(qty(l.qtyReceived()))).append("</td>")
                    .append("<td class=\"n").append(rej ? " late" : " dim").append("\">").append(esc(qty(l.qtyRejected()))).append("</td>")
                    .append("<td class=\"n b\">").append(esc(qty(accepted))).append("</td>")
                    .append("<td>").append(chip(condition(l.condition()), conditionTone(l.condition()), false)).append("</td>")
                    .append("<td class=\"n").append(l.stillDue() != null && l.stillDue().signum() > 0 ? " b" : " dim").append("\">")
                    .append(esc(l.stillDue() == null ? "—" : qty(l.stillDue().max(BigDecimal.ZERO)))).append("</td></tr>");
        }
        b.append("</tbody></table>");

        int s = 2;
        if (rejectedLines > 0) {
            b.append("<div class=\"keep\">").append(section(String.format("%02d", s++), "Rejected goods", rejectedLines + (rejectedLines == 1 ? " line" : " lines")));
            b.append("<table class=\"grid\"><thead><tr><th>Item</th><th class=\"n\" style=\"width:10%\">Qty</th><th class=\"n\" style=\"width:16%\">Value</th><th style=\"width:42%\">Reason</th></tr></thead><tbody>");
            BigDecimal rejValue = BigDecimal.ZERO;
            for (GrnLine l : gr.lines()) {
                if (nz(l.qtyRejected()).signum() <= 0) continue;
                BigDecimal v = nz(l.qtyRejected()).multiply(nz(l.unitCost()));
                rejValue = rejValue.add(v);
                b.append("<tr><td class=\"d\">").append(esc(orDash(l.item()))).append("</td><td class=\"n\">").append(esc(qty(l.qtyRejected())))
                        .append("</td><td class=\"n\">").append(esc(money(v))).append("</td><td>")
                        .append(esc(blank(l.rejectionReason()) ? condition(l.condition()) : l.rejectionReason().trim())).append("</td></tr>");
            }
            b.append("<tr class=\"total\"><td>Total rejected</td><td class=\"n\">").append(esc(qty(rejected))).append("</td><td class=\"n\">")
                    .append(esc(money(rejValue))).append("</td><td></td></tr></tbody></table>");
            b.append("<div class=\"foot-note\">Rejected goods are held for collection at the supplier's cost. Please issue a credit note quoting ")
                    .append(esc(gr.number())).append(gr.poNumber() == null ? "" : " and order " + esc(gr.poNumber())).append(".</div></div>");
        }

        if (!blank(gr.notes())) b.append(section(String.format("%02d", s), "Receiving notes", null)).append(prose(gr.notes()));

        boolean posted = gr.postedAt() != null;
        b.append(signatures("Delivery sign-off",
                "Quantities were counted at delivery. Goods are accepted subject to inspection; signing does not accept latent defects.",
                List.of(new Signatory("Delivered by (driver / supplier)", null, null, null),
                        new Signatory("Received by", gr.receivedByName(), DocumentFormat.shortDate(gr.receivedDate()),
                                posted ? "Posted to stock " + stamp(gr.postedAt()) : null),
                        new Signatory("Checked by", null, null, null))));

        String fp = fingerprint("GRN", gr.number(), gr.status(), gr.poNumber(), gr.receivedDate(),
                gr.lines().stream().map(l -> l.item() + "|" + l.qtyReceived() + "|" + l.qtyRejected() + "|" + l.lotNumber()).toList(),
                gr.postedAt(), gr.reversedAt());
        String footer = footer(co.footerLine(), "Goods received note " + gr.number(), issued, fp);
        return page("Goods received note " + gr.number(), brand, false, "Goods received note " + gr.number(), footer,
                grnWatermark(gr.status()), b.toString());
    }

    static String condition(String c) {
        if (blank(c)) return "Good";
        String t = c.trim().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    static Tone conditionTone(String c) {
        if (blank(c) || "GOOD".equalsIgnoreCase(c.trim())) return Tone.OK;
        String u = c.trim().toUpperCase(Locale.ROOT);
        if (u.contains("DAMAGE") || u.contains("REJECT") || u.contains("WRONG") || u.contains("EXPIRED")) return Tone.BAD;
        return Tone.WARN;
    }

    // ══ Remittance advice ═════════════════════════════════════════════════════

    public static String remittance(DocumentBranding brand, Company co, Remittance r, String issued) {
        return DocumentFormat.inCurrency(r.currency(), () -> buildRemittance(brand, co, r, issued));
    }

    private static String buildRemittance(DocumentBranding brand, Company co, Remittance r, String issued) {
        StringBuilder b = new StringBuilder(14000);
        b.append(letterhead(brand, co));

        String ref = blank(r.paymentReference()) ? null : r.paymentReference().trim();
        b.append(titleBlock("Payment notification", "Remittance advice", ref == null ? null : "Payment " + ref,
                List.of(new Chip("Paid", Tone.OK))));

        BigDecimal paid = r.lines().stream().map(l -> nz(l.amountPaid())).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Fact> details = new ArrayList<>();
        details.add(new Fact("Paid on", DocumentFormat.shortDate(r.paidOn())));
        details.add(new Fact("Payment reference", ref));
        details.add(new Fact("Paid into", r.bankLine()));
        details.add(new Fact("Invoices settled", String.valueOf(r.lines().size())));
        b.append(hero("Amount paid", money(paid),
                foreign(r.currency()) ? "Paid in " + r.currency().trim().toUpperCase(Locale.ROOT) : null, details));

        Party paidBy = new Party("Paid by", co.name(), invoiceFreeLines(co));
        b.append(parties(List.of(r.payee(), paidBy)));

        b.append(section("01", "Invoices settled by this payment", null));
        b.append("<table class=\"grid\"><thead><tr><th>Your invoice</th><th style=\"width:17%\">Our reference</th>")
                .append("<th style=\"width:13%\">Invoice date</th><th style=\"width:13%\">Order</th><th style=\"width:12%\">Due</th>")
                .append("<th class=\"n\" style=\"width:14%\">Invoice total</th><th class=\"n\" style=\"width:14%\">Paid</th></tr></thead><tbody>");
        BigDecimal gross = BigDecimal.ZERO;
        for (RemittanceLine l : r.lines()) {
            gross = gross.add(nz(l.invoiceTotal()));
            b.append("<tr><td class=\"d\">").append(esc(orDash(l.supplierInvoiceRef()))).append("</td><td>").append(esc(orDash(l.ourReference())))
                    .append("</td><td>").append(esc(orDash(DocumentFormat.shortDate(l.invoiceDate())))).append("</td><td>").append(esc(orDash(l.poNumber())))
                    .append("</td><td>").append(esc(orDash(DocumentFormat.shortDate(l.dueDate())))).append("</td><td class=\"n\">")
                    .append(esc(money(l.invoiceTotal()))).append("</td><td class=\"n b\">").append(esc(money(l.amountPaid()))).append("</td></tr>");
        }
        b.append("<tr class=\"total\"><td colspan=\"5\">Total</td><td class=\"n\">").append(esc(money(gross))).append("</td><td class=\"n\">")
                .append(esc(money(paid))).append("</td></tr></tbody></table>");

        b.append(section("02", "About this payment", null));
        b.append("<div class=\"prose\"><p>Please allocate this payment to the invoices listed and allow up to two working days for the funds to reflect.")
                .append(" If an amount differs from your records, contact us").append(blank(co.email()) ? "" : " at " + esc(co.email()))
                .append(" quoting the payment reference.</p><p>We pay only into the bank account held on record for you. If you receive a request")
                .append(" to change banking details that appears to come from us, please confirm it with us by phone before acting on it.</p></div>");

        String fp = fingerprint("REM", ref, r.paidOn(), r.currency(), paid,
                r.lines().stream().map(l -> l.ourReference() + "|" + l.amountPaid()).toList());
        String footer = footer(co.footerLine(), "Remittance advice" + (ref == null ? "" : " " + ref), issued, fp);
        return page("Remittance advice", brand, false, "Remittance advice" + (ref == null ? "" : " · " + ref), footer, null, b.toString());
    }

    private static List<String> invoiceFreeLines(Company co) {
        List<String> l = new ArrayList<>(co.lines());
        if (!blank(co.taxLine())) l.add(co.taxLine());
        return l;
    }
}
