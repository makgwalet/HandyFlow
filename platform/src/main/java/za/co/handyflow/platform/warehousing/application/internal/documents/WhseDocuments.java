package za.co.handyflow.platform.warehousing.application.internal.documents;

import za.co.handyflow.platform.shared.InvoiceVat;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.warehousing.application.internal.WhseZpl;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocKit.Chip;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocKit.Sum;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocKit.Tone;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocKit.*;

/**
 * The five Warehousing documents, built as complete HTML pages for the shared renderer:
 *
 * <ul>
 *   <li><b>Client invoice</b> — amount due and how to pay first, then the charges, then how the storage was worked out
 *       item by item and every handling charge. Says "Tax invoice" only when VAT is charged and the operator has a VAT
 *       number; a draft or rejected invoice carries a watermark.</li>
 *   <li><b>Packing slip and delivery note</b> — what is in the delivery (lot, expiry and serials), the packages, how to
 *       handle it, and a receipt panel for the customer. Never shows the internal order status or notes.</li>
 *   <li><b>Dispatch manifest</b> — one row per delivery with packages, weight and a place to sign, then the contents.</li>
 *   <li><b>Stock statement</b> — stock by item with lot, expiry and condition, held and damaged stock marked.</li>
 *   <li><b>Package label</b> — 100 x 150 mm, black only, for thermal printers.</li>
 * </ul>
 *
 * Pure Java: no Spring, no JPA. The time zone is always handed in.
 */
public final class WhseDocuments {

    private WhseDocuments() {}

    /** Stock whose expiry is this close is counted as expiring soon on the statement. */
    static final int EXPIRING_DAYS = 30;
    private static final int LABEL_ITEMS = 4;
    private static final int SERIALS_SHOWN = 24;

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static String money(BigDecimal v) { return DocumentFormat.money(v); }

    /** A quantity with thousands grouped and no trailing zeros: 1 240, 12.5. */
    static String qty(BigDecimal v) {
        BigDecimal s = nz(v).stripTrailingZeros();
        return DocumentFormat.number(s, Math.max(0, Math.min(3, s.scale())));
    }

    /** A rate with at least two and at most four decimals: R 4.50, R 0.1250. */
    static String rate(BigDecimal v) {
        BigDecimal s = nz(v).stripTrailingZeros();
        return "R" + '\u00A0' + DocumentFormat.number(s, Math.max(2, Math.min(4, s.scale())));
    }

    private static String day(LocalDate d) { return DocumentFormat.shortDate(d); }

    static String day(Instant i, ZoneId zone) { return i == null ? "" : day(i.atZone(zone).toLocalDate()); }

    static String stamp(Instant i, ZoneId zone) {
        return i == null ? "" : DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH).format(i.atZone(zone));
    }

    private static String kg(BigDecimal v) { return v == null || v.signum() <= 0 ? null : qty(v.setScale(2, RoundingMode.HALF_UP)) + "\u00A0kg"; }

    private static String count(int n, String one, String many) { return n + " " + (n == 1 ? one : many); }

    private static String words(String code) {
        if (blank(code)) return "";
        String s = code.trim().toLowerCase(Locale.ENGLISH).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static List<String> addressLines(String address) {
        List<String> out = new ArrayList<>();
        if (address != null) for (String l : address.split("\\R")) if (!l.isBlank()) out.add(l.trim());
        return out;
    }

    // ══ Client invoice ════════════════════════════════════════════════════════

    /** SARS lets a document call itself a tax invoice only when tax is charged by a supplier with a VAT number. */
    static boolean isTaxInvoice(Company co, Invoice inv) {
        return (inv.vatType() == null ? nz(inv.vat()).signum() > 0 : InvoiceVat.taxInvoice(inv.vatType())) && !blank(co.vatNumber());
    }

    static String invoiceWatermark(String status) {
        if ("DRAFT".equals(status)) return "DRAFT";
        if ("REJECTED".equals(status)) return "REJECTED";
        return null;
    }

    public static String invoice(DocumentBranding brand, Company co, Invoice inv, LocalDate today, String issued) {
        boolean tax = isTaxInvoice(co, inv);
        boolean issuedInvoice = invoiceWatermark(inv.status()) == null;
        String kindName = tax ? "Tax invoice" : "Invoice";
        BigDecimal paid = nz(inv.paid());
        BigDecimal due = nz(inv.total()).subtract(paid).max(BigDecimal.ZERO);
        StringBuilder b = new StringBuilder(24000);
        b.append(letterhead(brand, co));

        List<Chip> chips = new ArrayList<>();
        if ("DRAFT".equals(inv.status())) chips.add(new Chip("Draft · not yet approved", Tone.WARN));
        else if ("REJECTED".equals(inv.status())) chips.add(new Chip("Rejected · do not pay", Tone.BAD));
        else if (due.signum() == 0) chips.add(new Chip("Paid in full", Tone.OK));
        else if (inv.dueDate() != null && today != null && inv.dueDate().isBefore(today)) chips.add(new Chip("Overdue", Tone.BAD));
        else if (paid.signum() > 0) chips.add(new Chip("Part paid", Tone.INFO));
        b.append(titleBlock("Warehousing services", kindName, inv.number(), chips, null));

        if (!issuedInvoice) {
            b.append(notice("REJECTED".equals(inv.status()) ? Tone.BAD : Tone.WARN,
                    "REJECTED".equals(inv.status()) ? "This invoice was rejected and must not be paid" : "Draft for checking. This is not a tax invoice and must not be paid",
                    nz(inv.vat()).signum() > 0 && blank(co.vatNumber())
                            ? "<p>VAT is charged but no VAT number is set. Add it under Settings before approving.</p>" : null));
        }

        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Invoice date", day(inv.invoiceDate())));
        facts.add(new Fact("Billing period", period(inv.firstDay(), inv.lastDay())));
        facts.add(new Fact("Payment due", day(inv.dueDate())));
        if (!blank(inv.site())) facts.add(new Fact("Warehouse", inv.site()));
        b.append(facts(facts));

        List<String> to = new ArrayList<>(inv.billedTo().lines());
        if (!blank(inv.clientVatNumber())) to.add("VAT " + inv.clientVatNumber().trim());
        List<Party> parties = new ArrayList<>();
        parties.add(new Party("Billed to", inv.billedTo().name(), to));
        List<String> from = new ArrayList<>(co.lines());
        if (!blank(co.taxLine())) from.add(co.taxLine());
        parties.add(new Party("From", co.name(), from));
        b.append(parties(parties));

        List<Fact> hero = new ArrayList<>();
        if (issuedInvoice) hero.add(new Fact("Invoice total", money(inv.total())));
        if (paid.signum() > 0) hero.add(new Fact("Already paid", money(paid)));
        hero.add(new Fact(issuedInvoice ? "Payment reference" : "Invoice number", inv.number()));
        b.append(hero(!issuedInvoice ? ("REJECTED".equals(inv.status()) ? "Rejected total" : "Draft total") : due.signum() == 0 ? "Nothing left to pay" : "Amount due", money(due),
                !issuedInvoice || due.signum() == 0 || inv.dueDate() == null ? null : "by " + DocumentFormat.date(inv.dueDate()), hero));

        b.append(section("01", "Charges", null));
        b.append("<table class=\"grid\"><thead><tr><th>Description</th><th style=\"width:34%\">Period</th><th class=\"n\" style=\"width:20%\">")
                .append(inv.showsVat() ? "Amount excl. VAT" : "Amount").append("</th></tr></thead><tbody>");
        for (SummaryLine l : inv.charges()) {
            b.append("<tr><td class=\"d\">").append(esc(l.label())).append("</td><td class=\"muted\">").append(esc(period(inv.firstDay(), inv.lastDay())))
                    .append("</td><td class=\"n b\">").append(esc(money(l.amount()))).append("</td></tr>");
        }
        b.append("</tbody></table>");

        List<Sum> sums = new ArrayList<>();
        if (inv.showsVat()) {
            sums.add(new Sum("Subtotal excl. VAT", money(inv.subtotal()), false));
            sums.add(new Sum(inv.vatType() == null ? "VAT" + vatRate(inv.subtotal(), inv.vat()) : InvoiceVat.label(inv.vatType(), inv.vatRate()), money(inv.vat()), false));
            sums.add(new Sum("Total incl. VAT", money(inv.total()), paid.signum() == 0));
        } else {
            sums.add(new Sum("Total", money(inv.total()), paid.signum() == 0));
        }
        if (paid.signum() > 0) {
            sums.add(new Sum("Paid", money(paid.negate()), false));
            sums.add(new Sum("Amount due", money(due), true));
        }
        b.append(totals(issuedInvoice && due.signum() > 0 ? payment(co, inv) : notes(inv), sums));
        if (issuedInvoice && due.signum() > 0) b.append("<div class=\"foot-note\">").append(notes(inv)).append("</div>");

        int s = 2;
        // A long breakdown starts on its own page, so the first page stays a complete invoice; a short one stays with it.
        if (inv.storage().size() + inv.positions().size() + inv.handling().size() > 3) b.append("<div style=\"page-break-before:always\"></div>");
        if (!inv.storage().isEmpty() || !inv.positions().isEmpty()) b.append(storage(String.format("%02d", s++), inv));
        if (!inv.handling().isEmpty()) b.append(handling(String.format("%02d", s), inv));

        String fp = fingerprint("WHI", inv.number(), inv.status(), inv.subtotal(), inv.vat(), inv.total(), inv.billedTo().name(),
                inv.invoiceDate(), inv.firstDay(), inv.lastDay());
        String ref = kindName + " " + inv.number();
        return page(ref, brand, false, ref + " · " + inv.billedTo().name(), footer(co.footerLine(), ref, issued, fp),
                invoiceWatermark(inv.status()), b.toString());
    }

    static String period(LocalDate from, LocalDate to) {
        if (from == null) return day(to);
        if (to == null || from.equals(to)) return day(from);
        return day(from) + " to " + day(to);
    }

    /** " 15%" when the VAT is a whole or half percentage of the subtotal, otherwise nothing: a rate is never guessed. */
    static String vatRate(BigDecimal subtotal, BigDecimal vat) {
        if (nz(subtotal).signum() <= 0) return "";
        BigDecimal pct = vat.multiply(new BigDecimal("200")).divide(subtotal, 0, RoundingMode.HALF_UP).divide(new BigDecimal("2"), 1, RoundingMode.HALF_UP);
        BigDecimal back = subtotal.multiply(pct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        return back.subtract(vat).abs().compareTo(new BigDecimal("0.02")) <= 0 ? " " + DocumentFormat.percent(pct) : "";
    }

    private static String payment(Company co, Invoice inv) {
        Bank bank = co.bank();
        if (bank == null || !bank.complete()) {
            String ask = blank(co.email()) ? blank(co.phone()) ? null : co.phone() : co.email();
            return payPanel("How to pay", List.of(new Fact("Reference", inv.number())),
                    "Please ask us for our banking details" + (ask == null ? "." : ": " + ask + "."));
        }
        List<Fact> d = new ArrayList<>();
        d.add(new Fact("Bank", bank.bankName()));
        d.add(new Fact("Account name", co.name()));
        d.add(new Fact("Account number", bank.accountNumber()));
        if (!blank(bank.branchCode())) d.add(new Fact("Branch code", bank.branchCode()));
        d.add(new Fact("Reference", inv.number()));
        return payPanel("How to pay", d, "If you are told our bank details have changed, phone us on a number you already have before paying.");
    }

    private static String notes(Invoice inv) {
        List<String> n = new ArrayList<>();
        if (nz(inv.vat()).signum() == 0) n.add("No VAT has been charged on this invoice.");
        if (inv.minimumApplied()) n.add("The top-up brings this period's storage to the minimum charge agreed for your account.");
        if (!inv.storage().isEmpty() || !inv.handling().isEmpty()) n.add("The sections that follow show how each charge was worked out.");
        return esc(String.join(" ", n));
    }

    private static String storage(String no, Invoice inv) {
        StringBuilder b = new StringBuilder();
        b.append(section(no, "How storage was worked out", period(inv.firstDay(), inv.lastDay())));
        if (!inv.storage().isEmpty()) {
            b.append("<table class=\"grid\"><thead><tr><th>Item</th><th class=\"n\" style=\"width:9%\">Days</th><th class=\"n\" style=\"width:15%\">Average charged</th>")
                    .append("<th class=\"n\" style=\"width:15%\">Unit-days</th><th class=\"n\" style=\"width:17%\">Rate / unit / month</th><th class=\"n\" style=\"width:15%\">Amount</th></tr></thead><tbody>");
            int i = 0;
            BigDecimal sum = BigDecimal.ZERO;
            for (StorageLine l : inv.storage()) {
                sum = sum.add(nz(l.amount()));
                BigDecimal avg = l.days() == 0 ? BigDecimal.ZERO : nz(l.unitDays()).divide(BigDecimal.valueOf(l.days()), 1, RoundingMode.HALF_UP);
                b.append("<tr").append(i++ % 2 == 1 ? " class=\"zebra\"" : "").append("><td><div class=\"d\">").append(esc(l.sku())).append("</div>");
                String sub = blank(l.description()) ? "" : l.description().trim();
                if (nz(l.freeUnitDays()).signum() > 0) sub += (sub.isEmpty() ? "" : " · ") + qty(l.freeUnitDays()) + " unit-days free";
                if (!sub.isEmpty()) b.append("<div class=\"s\">").append(esc(sub)).append("</div>");
                b.append("</td><td class=\"n\">").append(l.days()).append("</td><td class=\"n\">").append(esc(qty(avg)))
                        .append("</td><td class=\"n\">").append(esc(qty(l.unitDays()))).append("</td><td class=\"n\">").append(esc(rate(l.monthlyRate())))
                        .append("</td><td class=\"n b\">").append(esc(money(l.amount()))).append("</td></tr>");
            }
            b.append("<tr class=\"total\"><td colspan=\"5\">Storage of goods</td><td class=\"n\">").append(esc(money(sum))).append("</td></tr></tbody></table>");
        }
        if (!inv.positions().isEmpty()) {
            b.append("<table class=\"grid\" style=\"margin-top:8pt\"><thead><tr><th>Pallet and bin positions</th><th class=\"n\" style=\"width:20%\">Position-days</th>")
                    .append("<th class=\"n\" style=\"width:22%\">Fee / position / month</th><th class=\"n\" style=\"width:15%\">Amount</th></tr></thead><tbody>");
            for (PositionLine p : inv.positions()) {
                b.append("<tr><td class=\"d\">").append(esc(count(p.positions(), "position used", "positions used"))).append("</td><td class=\"n\">")
                        .append(esc(qty(BigDecimal.valueOf(p.positionDays())))).append("</td><td class=\"n\">").append(esc(rate(p.monthlyFee())))
                        .append("</td><td class=\"n b\">").append(esc(money(p.amount()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }
        int dpm = !inv.storage().isEmpty() ? inv.storage().get(0).daysPerMonth() : inv.positions().get(0).daysPerMonth();
        b.append("<div class=\"foot-note\">Amount = ").append(inv.storage().isEmpty() ? "position-days" : "unit-days")
                .append(" x monthly rate / ").append(dpm)
                .append(inv.storage().isEmpty() ? "." : ". One unit held for one day is one unit-day.").append(esc(storageDifference(inv))).append("</div>");
        return b.toString();
    }

    /** Says so when the listed storage does not add up to what the invoice charges; nothing is hidden or adjusted. */
    static String storageDifference(Invoice inv) {
        StringBuilder out = new StringBuilder();
        BigDecimal goods = inv.storage().stream().map(l -> nz(l.amount())).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal positions = inv.positions().stream().map(p -> nz(p.amount())).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        if (goods.compareTo(nz(inv.goodsStorage())) != 0) out.append(" The storage listed adds up to ").append(money(goods)).append("; this invoice charges ").append(money(inv.goodsStorage())).append(".");
        if (positions.compareTo(nz(inv.positionFees())) != 0) out.append(" The position fees listed add up to ").append(money(positions)).append("; this invoice charges ").append(money(inv.positionFees())).append(".");
        return out.toString();
    }

    private static String handling(String no, Invoice inv) {
        StringBuilder b = new StringBuilder();
        b.append(section(no, "Handling charges", count((int) inv.handling().stream().filter(l -> !l.isTotal()).count(), "charge", "charges")));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:15%\">Date</th><th>Work done</th><th class=\"n\" style=\"width:13%\">Quantity</th>")
                .append("<th class=\"n\" style=\"width:15%\">Price (ZAR)</th><th class=\"n\" style=\"width:17%\">Amount (ZAR)</th></tr></thead><tbody>");
        int i = 0;
        for (HandlingLine l : inv.handling()) {
            if (l.isTotal()) {
                b.append("<tr class=\"total\"><td colspan=\"4\">").append(esc(l.description())).append("</td><td class=\"n\">").append(esc(l.amount())).append("</td></tr>");
                continue;
            }
            b.append("<tr").append(i++ % 2 == 1 ? " class=\"zebra\"" : "").append("><td class=\"nowrap\">").append(esc(l.date())).append("</td><td class=\"d\">").append(esc(l.description()))
                    .append("</td><td class=\"n\">").append(esc(l.quantity())).append("</td><td class=\"n\">").append(esc(l.unitPrice()))
                    .append("</td><td class=\"n b\">").append(esc(l.amount())).append("</td></tr>");
        }
        b.append("</tbody></table>");
        if (!blank(inv.handlingNote())) b.append("<div class=\"foot-note\">").append(esc(inv.handlingNote())).append("</div>");
        return b.toString();
    }

    // ══ Packing slip and delivery note ════════════════════════════════════════

    static String slipWatermark(String status) {
        if ("CANCELLED".equals(status)) return "CANCELLED";
        if ("PENDING".equals(status) || "PICKING".equals(status)) return "NOT PACKED";
        return null;
    }

    public static String packingSlip(DocumentBranding brand, Company co, PackingSlip p, ZoneId zone, String issued) {
        String ref = blank(p.orderReference()) ? "No reference" : p.orderReference().trim();
        StringBuilder b = new StringBuilder(20000);
        b.append(letterhead(brand, co));

        boolean backorders = p.lines().stream().anyMatch(l -> nz(l.backordered()).signum() > 0);
        List<Chip> chips = new ArrayList<>();
        if (p.deliveredAt() != null) chips.add(new Chip("Delivered " + day(p.deliveredAt(), zone), Tone.OK));
        if (backorders) chips.add(new Chip("Part delivery", Tone.WARN));
        b.append(titleBlock("Delivery note", "Packing slip", ref, chips, p.orderReference()));

        BigDecimal units = BigDecimal.ZERO, weight = BigDecimal.ZERO;
        for (SlipLine l : p.lines()) units = units.add(nz(l.shipped()));
        for (Pack k : p.packages()) weight = weight.add(nz(k.grossKg()));
        List<Fact> facts = new ArrayList<>();
        facts.add(p.shippedDate() != null ? new Fact("Shipped", day(p.shippedDate())) : new Fact("Ship by", day(p.requestedShipDate())));
        facts.add(new Fact("Carrier", p.carrier()));
        facts.add(new Fact("Tracking", p.trackingNumber()));
        if (!p.packages().isEmpty()) facts.add(new Fact("Packages", String.valueOf(p.packages().size())));
        facts.add(new Fact("Units", qty(units)));
        if (weight.signum() > 0) facts.add(new Fact("Gross weight", kg(weight)));
        b.append(facts(facts));

        b.append(parties(List.of(p.deliverTo(), p.sender(), p.dispatchedFrom())));
        b.append("<div class=\"slip\">").append(careNotice(p.lines().stream().map(SlipLine::care).toList()));

        b.append(section("01", "Contents", count(p.lines().size(), "line", "lines")));
        b.append("<table class=\"grid tight\"><thead><tr><th class=\"c\" style=\"width:4%\">#</th><th>Item</th><th style=\"width:27%\">Lot and expiry</th>")
                .append("<th class=\"n\" style=\"width:9%\">Ordered</th><th class=\"n\" style=\"width:10%\">Delivered</th>");
        if (backorders) b.append("<th class=\"n\" style=\"width:10%\">To follow</th>");
        b.append("<th class=\"c\" style=\"width:8%\">Check</th></tr></thead><tbody>");
        if (p.lines().isEmpty()) b.append("<tr><td colspan=\"").append(backorders ? 7 : 6).append("\" class=\"none\">No lines on this order.</td></tr>");
        int n = 1;
        for (SlipLine l : p.lines()) {
            b.append("<tr").append(n % 2 == 0 ? " class=\"zebra\"" : "").append("><td class=\"c muted\">").append(n++).append("</td><td><div class=\"d\">")
                    .append(esc(blank(l.description()) ? l.sku() : l.description())).append("</div>");
            List<String> sub = new ArrayList<>();
            if (!blank(l.description())) sub.add(l.sku());
            if (!blank(l.barcode())) sub.add(l.barcode());
            if (!sub.isEmpty()) b.append("<div class=\"s\">").append(esc(String.join(" · ", sub))).append("</div>");
            if (!l.serials().isEmpty()) b.append("<div class=\"s\">").append(esc(serials(l.serials()))).append("</div>");
            b.append("</td><td>");
            if (l.lots().isEmpty()) b.append("<span class=\"muted\">—</span>");
            for (LotQty q : l.lots()) {
                b.append("<div class=\"b\">").append(esc(q.lotNumber())).append(l.lots().size() > 1 ? "<span class=\"exp\"> x " + esc(qty(q.qty())) + "</span>" : "")
                        .append(q.expiry() == null ? "" : "<span class=\"exp\"> · exp " + esc(day(q.expiry())) + "</span>").append("</div>");
            }
            b.append("</td><td class=\"n\">").append(esc(qty(l.ordered()))).append("</td><td class=\"n b\">").append(esc(qty(l.shipped())))
                    .append(blank(l.uom()) ? "" : " <span class=\"exp\">" + esc(l.uom().toLowerCase(Locale.ENGLISH)) + "</span>").append("</td>");
            if (backorders) b.append("<td class=\"n").append(nz(l.backordered()).signum() > 0 ? " late" : " dim").append("\">").append(nz(l.backordered()).signum() > 0 ? esc(qty(l.backordered())) : "—").append("</td>");
            b.append("<td class=\"c\">").append(tickBox()).append("</td></tr>");
        }
        b.append("</tbody></table>");

        int s = 2;
        if (!p.packages().isEmpty()) {
            b.append("<div class=\"keep\">").append(section(String.format("%02d", s++), "Packages", weight.signum() > 0 ? "Total " + kg(weight) : null));
            b.append("<table class=\"grid tight\"><thead><tr><th style=\"width:22%\">Package</th><th>Type</th><th style=\"width:32%\">Size (L x W x H)</th><th class=\"n\" style=\"width:18%\">Gross weight</th></tr></thead><tbody>");
            for (Pack k : p.packages()) {
                b.append("<tr><td class=\"d\">").append(k.number()).append(" of ").append(p.packages().size()).append("</td><td>").append(esc(words(k.type())))
                        .append("</td><td>").append(esc(orDash(size(k.lengthMm(), k.widthMm(), k.heightMm())))).append("</td><td class=\"n b\">").append(esc(orDash(kg(k.grossKg())))).append("</td></tr>");
            }
            b.append("</tbody></table></div>");
        }

        b.append("<div class=\"keep\">").append(section(String.format("%02d", s), "Received by customer", "Please check before signing"));
        b.append("<table class=\"rcv\" style=\"margin-top:5pt\"><tr><td style=\"width:50%\"><div class=\"lbl\">Condition</div>")
                .append("<div class=\"opt\">").append(tickBox()).append(" Complete, good order &#160;&#160; ").append(tickBox()).append(" Short or damaged</div></td>")
                .append("<td><div class=\"lbl\">What is short or damaged</div></td></tr></table>");
        b.append("<div class=\"signs-tight\">").append(signatures(null, null, List.of(
                new Signatory("Packed by", null, null, null),
                new Signatory("Driver", null, null, null),
                new Signatory("Received by", p.receivedBy(), day(p.deliveredAt(), zone),
                        p.deliveredAt() == null ? null : "Delivery recorded " + stamp(p.deliveredAt(), zone))))).append("</div>");
        b.append("</div></div>");

        String fp = fingerprint("SLIP", ref, p.status(), p.lines().stream().map(l -> l.sku() + "|" + qty(l.shipped()) + "|" + l.lots()).toList());
        return page("Packing slip " + ref, brand, false, "Packing slip " + ref + " · " + orDash(p.deliverTo().name()),
                footer(co.footerLine(), "Packing slip " + ref, issued, fp), slipWatermark(p.status()), b.toString());
    }

    static String serials(List<String> all) {
        String head = "Serials " + String.join(", ", all.subList(0, Math.min(SERIALS_SHOWN, all.size())));
        return all.size() > SERIALS_SHOWN ? head + " and " + (all.size() - SERIALS_SHOWN) + " more" : head;
    }

    static String size(Integer l, Integer w, Integer h) { return l == null || w == null || h == null ? null : l + " x " + w + " x " + h + " mm"; }

    /** The handling words that apply to a set of goods, most serious first. */
    static List<String> careWords(List<Care> all) {
        boolean haz = false, fragile = false;
        Set<String> temps = new LinkedHashSet<>();
        for (Care c : all) {
            if (c == null) continue;
            haz |= c.hazardous();
            fragile |= c.fragile();
            if (!blank(c.temperatureClass()) && !"AMBIENT".equalsIgnoreCase(c.temperatureClass().trim())) temps.add(words(c.temperatureClass()));
        }
        List<String> out = new ArrayList<>();
        if (haz) out.add("Hazardous");
        out.addAll(temps);
        if (fragile) out.add("Fragile");
        return out;
    }

    private static String careNotice(List<Care> all) {
        List<String> w = careWords(all);
        if (w.isEmpty()) return "";
        boolean haz = w.contains("Hazardous");
        List<String> say = new ArrayList<>();
        if (haz) say.add("Contains goods marked hazardous. Carry the safety data sheet and required transport papers.");
        if (w.stream().anyMatch(x -> !"Hazardous".equals(x) && !"Fragile".equals(x))) say.add("Keep at the required temperature from loading to delivery.");
        return notice(haz ? Tone.BAD : Tone.WARN, "Handle with care: " + String.join(", ", w), say.isEmpty() ? null : "<p>" + esc(String.join(" ", say)) + "</p>");
    }

    // ══ Dispatch manifest ═════════════════════════════════════════════════════

    static String manifestWatermark(String status) {
        if ("CANCELLED".equals(status)) return "CANCELLED";
        return "OPEN".equals(status) ? "NOT LOADED" : null;
    }

    public static String manifest(DocumentBranding brand, Company co, Manifest m, ZoneId zone, String issued) {
        StringBuilder b = new StringBuilder(24000);
        b.append(letterhead(brand, co));
        List<Chip> chips = new ArrayList<>();
        switch (m.status() == null ? "" : m.status()) {
            case "OPEN" -> chips.add(new Chip("Open", Tone.WARN));
            case "LOADING" -> chips.add(new Chip("Loading", Tone.INFO));
            case "DISPATCHED" -> chips.add(new Chip("Dispatched", Tone.OK));
            case "CANCELLED" -> chips.add(new Chip("Cancelled", Tone.BAD));
            default -> { }
        }
        b.append(titleBlock("Transport", "Dispatch manifest", m.number(), chips, m.number()));

        int packages = 0;
        BigDecimal units = BigDecimal.ZERO, weight = BigDecimal.ZERO;
        List<Care> care = new ArrayList<>();
        for (ManifestOrder o : m.orders()) {
            packages += o.packages();
            weight = weight.add(nz(o.grossKg()));
            for (ManifestLine l : o.lines()) { units = units.add(nz(l.qty())); care.add(l.care()); }
        }
        b.append(facts(List.of(
                new Fact("Carrier", m.carrier()), new Fact("Vehicle", m.vehicle()), new Fact("Driver", m.driver()),
                new Fact("Loaded at", blank(m.site()) ? co.name() : m.site()),
                m.dispatchedAt() == null ? new Fact("Created", stamp(m.createdAt(), zone)) : new Fact("Dispatched", stamp(m.dispatchedAt(), zone)))));
        b.append(tiles(List.of(
                new Tile("Deliveries", String.valueOf(m.orders().size()), null, Tone.INFO),
                new Tile("Packages", packages == 0 ? "—" : String.valueOf(packages), packages == 0 ? "None recorded" : null, Tone.NEUTRAL),
                new Tile("Units", qty(units), null, Tone.NEUTRAL),
                new Tile("Gross weight", weight.signum() == 0 ? "—" : kg(weight), weight.signum() == 0 ? "Not weighed" : null, Tone.NEUTRAL))));
        String careBox = careNotice(care), notesBox = blank(m.notes()) ? "" : notice(Tone.INFO, "Notes for the driver", "<p>" + esc(m.notes()) + "</p>");
        if (!careBox.isEmpty() && !notesBox.isEmpty()) b.append("<table class=\"duo\"><tr><td>").append(careBox).append("</td><td>").append(notesBox).append("</td></tr></table>");
        else b.append(careBox).append(notesBox);

        b.append(section("01", "Deliveries", "The receiver signs next to each delivery"));
        b.append("<table class=\"grid\"><thead><tr><th class=\"c\" style=\"width:4%\">#</th><th style=\"width:15%\">Order</th><th>Deliver to</th><th class=\"n\" style=\"width:8%\">Packages</th>")
                .append("<th class=\"n\" style=\"width:8%\">Units</th><th class=\"n\" style=\"width:10%\">Weight</th><th style=\"width:17%;padding-left:9pt\">Received by (name)</th><th style=\"width:15%;padding-left:9pt\">Signature and time</th></tr></thead><tbody>");
        if (m.orders().isEmpty()) b.append("<tr><td colspan=\"8\" class=\"none\">No orders on this manifest yet.</td></tr>");
        int n = 1;
        for (ManifestOrder o : m.orders()) {
            BigDecimal u = o.lines().stream().map(l -> nz(l.qty())).reduce(BigDecimal.ZERO, BigDecimal::add);
            b.append("<tr><td class=\"c muted\">").append(n++).append("</td><td><div class=\"d\">").append(esc(orDash(o.orderReference()))).append("</div><div class=\"s\">").append(esc(o.client())).append("</div></td>");
            b.append("<td><div class=\"d\">").append(esc(orDash(o.shipToName()))).append("</div><div class=\"s\">").append(esc(String.join(", ", addressLines(o.shipToAddress())))).append("</div>");
            List<String> w = careWords(o.lines().stream().map(ManifestLine::care).toList());
            for (String x : w) b.append(chip(x, "Hazardous".equals(x) ? Tone.BAD : Tone.WARN, false)).append(" ");
            b.append("</td><td class=\"n b\">").append(o.packages() == 0 ? "—" : String.valueOf(o.packages())).append("</td><td class=\"n\">").append(esc(qty(u)))
                    .append("</td><td class=\"n\">").append(esc(orDash(kg(o.grossKg())))).append("</td><td class=\"sign-cell\" style=\"height:32pt\"></td><td class=\"sign-cell\"></td></tr>");
        }
        b.append("</tbody></table>");

        if (m.orders().stream().anyMatch(o -> !o.lines().isEmpty())) {
            b.append(section("02", "Load list", count((int) m.orders().stream().mapToLong(o -> o.lines().size()).sum(), "line", "lines")));
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:22%\">SKU</th><th>Description</th><th class=\"n\" style=\"width:12%\">Quantity</th><th class=\"c\" style=\"width:10%\">Loaded</th></tr></thead><tbody>");
            int k = 1;
            for (ManifestOrder o : m.orders()) {
                b.append("<tr class=\"grp\"><td colspan=\"4\">").append(k++).append(" · ").append(esc(orDash(o.orderReference()))).append(" · ").append(esc(orDash(o.shipToName()))).append("</td></tr>");
                for (ManifestLine l : o.lines()) {
                    b.append("<tr><td class=\"d\">").append(esc(l.sku())).append("</td><td>").append(esc(l.description())).append("</td><td class=\"n b\">").append(esc(qty(l.qty())))
                            .append(blank(l.uom()) ? "" : " <span class=\"muted\">" + esc(l.uom().toLowerCase(Locale.ENGLISH)) + "</span>").append("</td><td class=\"c\">").append(tickBox()).append("</td></tr>");
                }
            }
            b.append("</tbody></table>");
        }

        b.append(signatures("Release of the load", "The load was checked against this manifest before the vehicle left.", List.of(
                new Signatory("Loaded and checked by", null, null, null), new Signatory("Driver", m.driver(), null, null), new Signatory("Gate release", null, null, null))));

        String fp = fingerprint("DM", m.number(), m.status(), m.vehicle(), m.driver(), m.orders().stream().map(o -> o.orderReference() + "|" + o.packages() + "|" + o.lines()).toList());
        return page("Dispatch manifest " + m.number(), brand, true, "Dispatch manifest " + m.number() + (blank(m.vehicle()) ? "" : " · " + m.vehicle()),
                footer(co.footerLine(), "Dispatch manifest " + m.number(), issued, fp), manifestWatermark(m.status()), b.toString());
    }

    // ══ Stock statement ═══════════════════════════════════════════════════════

    /** Good stock that can be ordered: an expired lot is refused at dispatch, so it does not count. */
    private static boolean good(StockLine l, LocalDate asAt) { return "AVAILABLE".equals(l.status()) && (l.expiry() == null || !l.expiry().isBefore(asAt)); }

    private static BigDecimal available(StockLine l, LocalDate asAt) { return good(l, asAt) ? nz(l.onHand()).subtract(nz(l.allocated())) : BigDecimal.ZERO; }

    public static String stockStatement(DocumentBranding brand, Company co, StockStatement st, String issued) {
        StringBuilder b = new StringBuilder(32000);
        b.append(letterhead(brand, co));
        b.append(titleBlock("Stock held for " + st.client().name(), "Stock statement", "As at " + DocumentFormat.date(st.asAt()) + (blank(st.asAtTime()) ? "" : ", " + st.asAtTime()), List.of(), null));

        BigDecimal onHand = BigDecimal.ZERO, avail = BigDecimal.ZERO, alloc = BigDecimal.ZERO, held = BigDecimal.ZERO, soon = BigDecimal.ZERO;
        Map<String, List<StockLine>> bySku = new LinkedHashMap<>();
        Set<String> sites = new LinkedHashSet<>(), spots = new LinkedHashSet<>();
        for (StockLine l : st.lines()) {
            onHand = onHand.add(nz(l.onHand()));
            avail = avail.add(available(l, st.asAt()));
            alloc = alloc.add(nz(l.allocated()));
            if (!good(l, st.asAt())) held = held.add(nz(l.onHand()));
            if (l.expiry() != null && !l.expiry().isAfter(st.asAt().plusDays(EXPIRING_DAYS))) soon = soon.add(nz(l.onHand()));
            bySku.computeIfAbsent(l.sku(), k -> new ArrayList<>()).add(l);
            spots.add(l.warehouse() + "|" + l.location());
            if (!blank(l.warehouse())) sites.add(l.warehouse());
        }
        b.append(tiles(List.of(
                new Tile("Items", String.valueOf(bySku.size()), count(spots.size(), "location", "locations"), Tone.INFO),
                new Tile("On hand", qty(onHand), "units", Tone.NEUTRAL),
                new Tile("Available", qty(avail), qty(alloc) + " reserved for orders", Tone.OK),
                new Tile("Not available", qty(held), "on hold, damaged or expired", held.signum() > 0 ? Tone.WARN : Tone.NEUTRAL),
                new Tile("Expired or expiring", qty(soon), "within " + EXPIRING_DAYS + " days", soon.signum() > 0 ? Tone.BAD : Tone.NEUTRAL))));
        b.append(parties(List.of(st.client(), new Party("Held by", co.name(), sites.isEmpty() ? co.lines() : List.of(String.join(", ", sites))))));

        b.append(section("01", "Stock by item", null));
        b.append("<table class=\"grid\"><thead><tr><th>Location</th><th style=\"width:15%\">Lot</th><th style=\"width:13%\">Expiry</th><th style=\"width:14%\">Condition</th>")
                .append("<th class=\"n\" style=\"width:12%\">On hand</th><th class=\"n\" style=\"width:12%\">Reserved</th><th class=\"n\" style=\"width:12%\">Available</th></tr></thead><tbody>");
        if (st.lines().isEmpty()) b.append("<tr><td colspan=\"7\" class=\"none\">No stock is held at this date.</td></tr>");
        for (Map.Entry<String, List<StockLine>> e : bySku.entrySet()) {
            StockLine first = e.getValue().get(0);
            BigDecimal h = BigDecimal.ZERO, r = BigDecimal.ZERO, a = BigDecimal.ZERO;
            for (StockLine l : e.getValue()) { h = h.add(nz(l.onHand())); r = r.add(nz(l.allocated())); a = a.add(available(l, st.asAt())); }
            b.append("<tr class=\"sub\"><td colspan=\"4\">").append(esc(e.getKey())).append(blank(first.description()) ? "" : " <span class=\"muted\" style=\"font-weight:400\">" + esc(first.description()) + "</span>")
                    .append(blank(first.uom()) ? "" : " <span class=\"small\" style=\"font-weight:400\">(" + esc(first.uom().toLowerCase(Locale.ENGLISH)) + ")</span>")
                    .append("</td><td class=\"n\">").append(esc(qty(h))).append("</td><td class=\"n\">").append(esc(qty(r))).append("</td><td class=\"n\">").append(esc(qty(a))).append("</td></tr>");
            for (StockLine l : e.getValue()) {
                boolean ok = good(l, st.asAt());
                boolean expired = l.expiry() != null && l.expiry().isBefore(st.asAt());
                boolean near = l.expiry() != null && !l.expiry().isAfter(st.asAt().plusDays(EXPIRING_DAYS));
                b.append("<tr").append(ok ? "" : " class=\"held\"").append("><td style=\"padding-left:14pt\">").append(esc(l.location()))
                        .append(sites.size() > 1 && !blank(l.warehouse()) ? " <span class=\"muted\">" + esc(l.warehouse()) + "</span>" : "")
                        .append("</td><td>").append(esc(orDash(l.lotNumber()))).append("</td><td").append(near ? " class=\"late\"" : "").append(">")
                        .append(l.expiry() == null ? "—" : esc(day(l.expiry())) ).append("</td><td>").append(condition("AVAILABLE".equals(l.status()) && expired ? "EXPIRED" : l.status()))
                        .append("</td><td class=\"n\">").append(esc(qty(l.onHand()))).append("</td><td class=\"n").append(nz(l.allocated()).signum() == 0 ? " dim" : "").append("\">").append(esc(qty(l.allocated())))
                        .append("</td><td class=\"n").append(available(l, st.asAt()).signum() == 0 ? " dim" : "").append("\">").append(esc(qty(available(l, st.asAt())))).append("</td></tr>");
            }
        }
        if (!st.lines().isEmpty()) b.append("<tr class=\"total\"><td colspan=\"4\">Total units</td><td class=\"n\">").append(esc(qty(onHand))).append("</td><td class=\"n\">").append(esc(qty(alloc))).append("</td><td class=\"n\">").append(esc(qty(avail))).append("</td></tr>");
        b.append("</tbody></table>");
        b.append("<div class=\"foot-note\">Available is stock in good condition that is not reserved for an order. Please tell us about any difference from your own records.</div>");

        String fp = fingerprint("STOCK", st.client().name(), st.asAt(), st.asAtTime(), st.lines());
        return page("Stock statement " + st.client().name(), brand, true, "Stock statement · " + st.client().name() + " · " + day(st.asAt()),
                footer(co.footerLine(), "Stock statement", issued, fp), null, b.toString());
    }

    private static String condition(String status) {
        return switch (status == null ? "" : status) {
            case "AVAILABLE" -> chip("Good", Tone.OK, false);
            case "QUARANTINE" -> chip("On hold", Tone.WARN, false);
            case "DAMAGED" -> chip("Damaged", Tone.BAD, false);
            case "EXPIRED" -> chip("Expired", Tone.BAD, false);
            case "BLOCKED" -> chip("Blocked", Tone.BAD, false);
            default -> chip(words(status), Tone.NEUTRAL, false);
        };
    }

    // ══ Package label ═════════════════════════════════════════════════════════

    /** What the label's barcode holds; the same text as the ZPL shipping label, so either label scans the same. */
    static String labelCode(PackageLabel d) { return WhseZpl.asciiSafe(WhseZpl.clean(d.orderReference(), 30)) + "-P" + d.packageNo(); }

    public static String packageLabel(PackageLabel d) {
        StringBuilder b = new StringBuilder(8000);
        b.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>Label ").append(esc(labelCode(d))).append("</title><style>").append(LABEL_CSS).append("</style></head><body><div class=\"lb\">");
        b.append("<table class=\"from\"><tr><td><div class=\"k\">From</div><div class=\"fn\">").append(esc(d.fromName())).append("</div>");
        String addr = String.join(", ", addressLines(d.fromAddress()));
        if (!addr.isEmpty()) b.append("<div>").append(esc(clip(addr, 90))).append("</div>");
        if (!blank(d.fromPhone())) b.append("<div>Tel ").append(esc(d.fromPhone())).append("</div>");
        b.append("</td><td class=\"pk\"><div class=\"k\">Package</div><div class=\"pn\">").append(d.packageNo()).append(" / ").append(d.packageCount()).append("</div></td></tr></table>");

        List<String> to = addressLines(d.shipToAddress());
        boolean longTo = orDash(d.shipToName()).length() > 34 || to.size() > 3 || to.stream().anyMatch(l -> l.length() > 44);
        b.append("<div class=\"to\"><div class=\"k\">Deliver to</div><div class=\"tn").append(longTo ? " sm" : "").append("\">").append(esc(clip(orDash(d.shipToName()), 84))).append("</div>");
        // Nothing of the address may go missing: lines past the fourth share the fifth.
        if (to.size() > 5) { List<String> t5 = new ArrayList<>(to.subList(0, 4)); t5.add(String.join(", ", to.subList(4, to.size()))); to = t5; }
        for (String l : to) b.append("<div class=\"ta").append(longTo ? " sm" : "").append("\">").append(esc(clip(l, 110))).append("</div>");
        b.append("</div>");

        List<String> care = careWords(d.care() == null ? List.of() : List.of(d.care()));
        if (!care.isEmpty()) b.append("<div class=\"care\">").append(esc(String.join(" · ", care).toUpperCase(Locale.ENGLISH))).append("</div>");

        b.append("<table class=\"fx\"><tr><td><div class=\"k\">Order</div><div class=\"v").append(orDash(d.orderReference()).length() > 19 ? " vs" : "").append("\">").append(esc(clip(orDash(d.orderReference()), 56))).append("</div></td><td><div class=\"k\">Sender</div><div class=\"v\">")
                .append(esc(clip(orDash(d.sender()), 40))).append("</div></td></tr><tr><td><div class=\"k\">Weight</div><div class=\"v\">").append(esc(orDash(kg(d.grossKg())))).append("</div></td><td><div class=\"k\">")
                .append(esc(blank(words(d.type())) ? "Size" : words(d.type()))).append("</div><div class=\"v\">").append(esc(orDash(size(d.lengthMm(), d.widthMm(), d.heightMm())))).append("</div></td></tr>");
        if (!blank(d.carrier()) || !blank(d.trackingNumber()))
            b.append("<tr><td><div class=\"k\">Carrier</div><div class=\"v").append(orDash(d.carrier()).length() > 19 ? " vs" : "").append("\">").append(esc(clip(orDash(d.carrier()), 56))).append("</div></td><td><div class=\"k\">Tracking</div><div class=\"v").append(orDash(d.trackingNumber()).length() > 19 ? " vs" : "").append("\">").append(esc(clip(orDash(d.trackingNumber()), 56))).append("</div></td></tr>");
        b.append("</table>");

        if (!d.items().isEmpty()) {
            List<String> it = new ArrayList<>();
            for (LabelItem i : d.items().subList(0, Math.min(LABEL_ITEMS, d.items().size()))) it.add(qty(i.qty()) + " x " + i.sku());
            if (d.items().size() > LABEL_ITEMS) it.add("and " + count(d.items().size() - LABEL_ITEMS, "more item", "more items"));
            b.append("<div class=\"ct\"><span class=\"k\">Contents</span> ").append(esc(String.join(", ", it))).append("</div>");
        }
        String code = labelCode(d);
        String uri = Code128.dataUri(code, 90);
        b.append("<div class=\"code\">");
        if (uri != null) b.append("<img src=\"").append(uri).append("\" alt=\"\" style=\"width:").append(String.format(Locale.ROOT, "%.2fmm", Code128.widthMm(code, 90))).append(";height:19mm\"/>");
        b.append("<div class=\"ctx\">").append(esc(code)).append("</div></div></div></body></html>");
        return b.toString();
    }

    private static String clip(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max - 3).trim() + "..."; }

    static final String LABEL_CSS = """
            @page { size: 100mm 150mm; margin: 0; }
            * { box-sizing: border-box; }
            body { margin: 0; font-family: 'Liberation Sans', sans-serif; font-size: 7.6pt; line-height: 1.3; color: #000000; }
            table { border-collapse: collapse; width: 100%; }
            td { vertical-align: top; padding: 0; }
            .lb { position: relative; width: 100mm; height: 149.5mm; padding: 4mm 5mm; overflow: hidden; }
            .k { font-size: 6pt; font-weight: 700; letter-spacing: 0.8pt; text-transform: uppercase; }
            .from { border-bottom: 1.4pt solid #000000; }
            .from td { padding-bottom: 2.5mm; }
            .fn { font-size: 9pt; font-weight: 700; }
            .pk { width: 27mm; text-align: right; }
            .pn { font-size: 21pt; font-weight: 700; line-height: 1.1; white-space: nowrap; }
            .to { padding: 3mm 0 3mm 0; min-height: 34mm; }
            .tn { font-size: 17pt; font-weight: 700; line-height: 1.12; margin: 0.8mm 0 1mm 0; }
            .ta { font-size: 11.5pt; line-height: 1.28; }
            .care { background: #000000; color: #FFFFFF; font-size: 12pt; font-weight: 700; letter-spacing: 1.2pt; text-align: center; padding: 1.6mm 0; margin-bottom: 0; }
            .fx { border-top: 1.4pt solid #000000; }
            .fx td { width: 50%; padding: 1.4mm 2mm 1.4mm 0; border-bottom: 0.6pt solid #000000; }
            .fx td + td { border-left: 0.6pt solid #000000; padding-left: 2.5mm; }
            .v { font-size: 9.6pt; font-weight: 700; }
            .vs { font-size: 7.2pt; line-height: 1.25; word-wrap: break-word; }
            .tn.sm { font-size: 13pt; }
            .ta.sm { font-size: 9.6pt; }
            .ct { padding-top: 1.6mm; font-size: 7.6pt; }
            .code { position: absolute; left: 5mm; bottom: 4mm; width: 90mm; text-align: center; }
            .ctx { font-size: 9pt; font-weight: 700; letter-spacing: 1pt; margin-top: 1mm; }
            """;
}
