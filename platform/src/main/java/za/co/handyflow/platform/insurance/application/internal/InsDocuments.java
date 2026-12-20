package za.co.handyflow.platform.insurance.application.internal;

import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * The Insurance PDFs, built as finished HTML in code (every value escaped here) and printed by the shared renderer through the
 * pass-through template {@code insurance-document}. Plain data in, HTML out: no database, no Spring, so it can be tested alone.
 */
public final class InsDocuments {
    private InsDocuments() {}

    public record Company(String name, List<String> lines, String footer) {}
    public record PolicyV(String number, String insurer, String line, String status, String assetReference, LocalDate start, LocalDate expiry,
                          BigDecimal sumInsured, BigDecimal premium, String frequency, BigDecimal excess, String contact, String notes) {}
    public record ItemV(String description, String reference, BigDecimal sumInsured, String notes) {}
    public record ContactV(String role, String name, String phone, String email) {}
    public record ClaimV(String number, String status, String type, LocalDate incidentDate, String location, String description, String reporter,
                         String policyNumber, String insurer, String insurerReference, BigDecimal estimatedLoss, LocalDate submittedOn, BigDecimal submittedAmount,
                         BigDecimal approvedAmount, BigDecimal excess, BigDecimal settlement, LocalDate settledOn, String decisionReason, boolean outsideTerm) {}
    public record EventV(String when, String who, String text) {}
    public record DocV(String type, String fileName) {}

    // ── helpers ──────────────────────────────────────────────────────────────

    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> b.append("&amp;"); case '<' -> b.append("&lt;"); case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;"); case '\'' -> b.append("&#39;");
                default -> { if (c >= 32 || c == '\n' || c == '\t') b.append(c); }
            }
        }
        return b.toString();
    }
    static boolean blank(String s) { return s == null || s.isBlank(); }
    static String dash(String s) { return blank(s) ? "—" : esc(s.trim()); }
    static String date(LocalDate d) { return d == null ? "—" : DocumentFormat.date(d); }
    static String money(BigDecimal v) { return v == null ? "—" : DocumentFormat.money(v); }
    static String words(String s) {
        if (blank(s)) return "";
        String t = s.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
    static String freq(String f) { return "MONTHLY".equals(f) ? "per month" : "QUARTERLY".equals(f) ? "per quarter" : "ANNUAL".equals(f) ? "per year" : ""; }

    private static final String CSS = """
            @page { size: A4; margin: 15mm 16mm 18mm 16mm; @bottom-right { content: "Page " counter(page) " of " counter(pages); font-size: 7pt; color: #64748B; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 9pt; color: #1F2937; margin: 0; line-height: 1.42; }
            table { border-collapse: collapse; width: 100%; }
            td, th { vertical-align: top; padding: 0; text-align: left; }
            .n { text-align: right; white-space: nowrap; }
            .muted { color: #64748B; } .small { font-size: 7.6pt; color: #64748B; } .b { font-weight: 700; color: #0F172A; }
            .bar { height: 4pt; margin-bottom: 10pt; }
            .co { font-size: 17pt; font-weight: 700; } .logo { max-height: 42pt; max-width: 190pt; }
            .lh-r { text-align: right; font-size: 7.8pt; color: #475569; line-height: 1.5; }
            .kind { font-size: 7.4pt; font-weight: 700; letter-spacing: 1.5pt; text-transform: uppercase; margin-top: 12pt; }
            .title { font-size: 19pt; font-weight: 700; color: #0F172A; line-height: 1.15; margin-top: 2pt; }
            .sub { font-size: 9.5pt; font-weight: 700; color: #475569; margin-top: 3pt; }
            .chip { display: inline-block; padding: 1.5pt 7pt; border-radius: 8pt; font-size: 7pt; font-weight: 700; text-transform: uppercase; background: #EEF2F6; color: #475569; }
            .ok { background: #E3F4E8; color: #166534; } .warn { background: #FDF1D6; color: #8A4B08; } .bad { background: #FCE4E2; color: #B42318; }
            .facts { margin-top: 10pt; } .facts td { padding: 5pt 12pt 5pt 0; border-bottom: 0.5pt solid #E2E8F0; width: 25%; }
            .lbl { font-size: 6.6pt; letter-spacing: 0.9pt; text-transform: uppercase; color: #64748B; font-weight: 700; }
            .v { font-weight: 700; color: #0F172A; }
            .sec { margin-top: 14pt; margin-bottom: 4pt; font-size: 8pt; font-weight: 700; letter-spacing: 1.2pt; text-transform: uppercase; border-bottom: 0.8pt solid #CBD5E1; padding-bottom: 2pt; page-break-after: avoid; }
            .grid th { font-size: 7pt; text-transform: uppercase; letter-spacing: 0.6pt; color: #64748B; padding: 4pt 6pt; border-bottom: 1pt solid #CBD5E1; }
            .grid td { padding: 5pt 6pt; border-bottom: 0.5pt solid #E2E8F0; }
            .grid tr { page-break-inside: avoid; }
            .none { color: #64748B; font-style: italic; padding: 4pt 0; }
            .note { margin-top: 10pt; padding: 7pt 9pt; background: #F8FAFC; border-left: 3pt solid #CBD5E1; font-size: 8pt; color: #475569; }
            .foot { margin-top: 18pt; padding-top: 5pt; border-top: 0.5pt solid #E2E8F0; font-size: 7pt; color: #64748B; }
            .sign td { padding-top: 26pt; width: 45%; border-bottom: 0.7pt solid #94A3B8; } .sign td.gap { border: 0; width: 10%; }
            """;

    private static String page(String title, DocumentBranding brand) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/><title>" + esc(title) + "</title><style>" + CSS + brand.css() + "</style></head><body>";
    }

    private static String head(DocumentBranding brand, Company co, String kind, String title, String sub, String chips) {
        StringBuilder b = new StringBuilder("<div class=\"bar accent-bg\"></div><table><tr><td>");
        if (brand.hasLogo()) b.append("<img class=\"logo\" src=\"").append(brand.logoDataUri()).append("\"/>");
        else b.append("<div class=\"co accent-text\">").append(esc(co.name())).append("</div>");
        b.append("</td><td class=\"lh-r\">");
        for (String l : co.lines()) b.append(esc(l)).append("<br/>");
        b.append("</td></tr></table><div class=\"kind accent-text\">").append(esc(kind)).append("</div><div class=\"title\">").append(esc(title)).append("</div>");
        if (!blank(sub)) b.append("<div class=\"sub\">").append(esc(sub)).append("</div>");
        if (!blank(chips)) b.append("<div style=\"margin-top:5pt\">").append(chips).append("</div>");
        return b.toString();
    }

    private static String chip(String text, String tone) { return "<span class=\"chip " + tone + "\">" + esc(text) + "</span>"; }
    private static String statusChip(String status) {
        String tone = switch (status == null ? "" : status) { case "ACTIVE", "SETTLED", "APPROVED" -> "ok"; case "LAPSED", "SCHEDULED", "PARTIALLY_APPROVED", "DISPUTED" -> "warn"; case "CANCELLED", "EXPIRED", "REJECTED" -> "bad"; default -> ""; };
        return chip(words(status), tone);
    }

    private static String facts(String... pairs) {
        StringBuilder b = new StringBuilder("<table class=\"facts\"><tr>");
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0 && i % 8 == 0) b.append("</tr><tr>");
            b.append("<td><div class=\"lbl\">").append(esc(pairs[i])).append("</div><div class=\"v\">").append(pairs[i + 1]).append("</div></td>");
        }
        return b.append("</tr></table>").toString();
    }
    private static String section(String t) { return "<div class=\"sec accent-text\">" + esc(t) + "</div>"; }
    private static String foot(Company co, String issued) {
        return "<div class=\"foot\">" + esc(co.footer()) + "<br/>Issued " + esc(issued) + ". Printed from HandyFlow.</div></body></html>";
    }

    private static String itemsTable(List<ItemV> items) {
        if (items.isEmpty()) return "<div class=\"none\">No items are listed on this policy.</div>";
        StringBuilder b = new StringBuilder("<table class=\"grid\"><thead><tr><th>Item</th><th>Reference</th><th class=\"n\">Sum insured</th></tr></thead><tbody>");
        BigDecimal total = BigDecimal.ZERO;
        for (ItemV i : items) {
            if (i.sumInsured() != null) total = total.add(i.sumInsured());
            b.append("<tr><td><span class=\"b\">").append(esc(i.description())).append("</span>").append(blank(i.notes()) ? "" : "<div class=\"small\">" + esc(i.notes()) + "</div>")
                    .append("</td><td>").append(dash(i.reference())).append("</td><td class=\"n\">").append(money(i.sumInsured())).append("</td></tr>");
        }
        return b.append("</tbody></table>").toString();
    }

    // ── 1. Policy schedule ───────────────────────────────────────────────────

    public static String schedule(DocumentBranding brand, Company co, PolicyV p, List<ItemV> items, List<ContactV> contacts, LocalDate today) {
        StringBuilder b = new StringBuilder(page("Policy schedule " + p.number(), brand));
        b.append(head(brand, co, "Insurance", "Policy schedule", p.number() + " · " + p.insurer(), statusChip(p.status())));
        b.append(facts("Type of cover", esc(words(p.line())), "Cover starts", date(p.start()), "Cover ends", date(p.expiry()), "Asset", dash(p.assetReference()),
                "Sum insured", money(p.sumInsured()), "Premium", p.premium() == null ? "—" : money(p.premium()) + " " + freq(p.frequency()), "Excess", money(p.excess()), "Insurer contact", dash(p.contact())));
        b.append(section("Items covered")).append(itemsTable(items));
        b.append(section("Contacts"));
        if (contacts.isEmpty()) b.append("<div class=\"none\">No contacts recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th>Role</th><th>Name</th><th>Phone</th><th>Email</th></tr></thead><tbody>");
            for (ContactV c : contacts) b.append("<tr><td>").append(esc(words(c.role()))).append("</td><td class=\"b\">").append(esc(c.name())).append("</td><td>").append(dash(c.phone())).append("</td><td>").append(dash(c.email())).append("</td></tr>");
            b.append("</tbody></table>");
        }
        if (!blank(p.notes())) b.append(section("Notes")).append("<div>").append(esc(p.notes())).append("</div>");
        b.append("<div class=\"note\">This is the business's own record of its cover. The insurer's policy wording and schedule are the legal document.</div>");
        return b.append(foot(co, DocumentFormat.date(today))).toString();
    }

    // ── 2. Proof of cover ────────────────────────────────────────────────────

    /** A letter confirming cover is in force. Only for cover that is in force on {@code today}: callers check, and this refuses otherwise. */
    public static String proofOfCover(DocumentBranding brand, Company co, PolicyV p, List<ItemV> items, LocalDate today) {
        if (!"ACTIVE".equals(p.status()) || p.start().isAfter(today) || p.expiry().isBefore(today)) throw new IllegalStateException("Proof of cover is only for cover in force today");
        StringBuilder b = new StringBuilder(page("Proof of cover " + p.number(), brand));
        b.append(head(brand, co, "Insurance", "Proof of cover", p.number(), chip("In force on " + DocumentFormat.date(today), "ok")));
        b.append("<p style=\"margin-top:12pt\">To whom it may concern,</p>");
        b.append("<p>This confirms that <span class=\"b\">").append(esc(co.name())).append("</span> holds ").append(esc(words(p.line()).toLowerCase(java.util.Locale.ROOT)))
                .append(" insurance with <span class=\"b\">").append(esc(p.insurer())).append("</span> under policy number <span class=\"b\">").append(esc(p.number()))
                .append("</span>, in force from ").append(date(p.start())).append(" to ").append(date(p.expiry())).append(".</p>");
        b.append(facts("Insurer", esc(p.insurer()), "Policy number", esc(p.number()), "Cover from", date(p.start()), "Cover until", date(p.expiry()),
                "Total sum insured", money(p.sumInsured()), "Excess", money(p.excess())));
        b.append(section("Items covered")).append(itemsTable(items));
        b.append("<div class=\"note\">This letter is issued by the insured business from its own records, as at ").append(esc(DocumentFormat.date(today)))
                .append(". It is not issued by the insurer. For confirmation from the insurer, contact them with the policy number above.</div>");
        b.append("<table class=\"sign\"><tr><td></td><td class=\"gap\"></td><td></td></tr><tr><td class=\"small\" style=\"border:0;padding-top:2pt\">Signature</td><td class=\"gap\"></td><td class=\"small\" style=\"border:0;padding-top:2pt\">Name and position</td></tr></table>");
        return b.append(foot(co, DocumentFormat.date(today))).toString();
    }

    // ── 3. Renewal comparison ────────────────────────────────────────────────

    /** Percentage change from old to new, one decimal, or null when it cannot be worked out. */
    public static BigDecimal changePct(BigDecimal oldV, BigDecimal newV) {
        if (oldV == null || newV == null || oldV.signum() == 0) return null;
        return newV.subtract(oldV).multiply(BigDecimal.valueOf(100)).divide(oldV, 1, RoundingMode.HALF_UP);
    }
    private static String changeCell(BigDecimal oldV, BigDecimal newV, boolean higherIsWorse) {
        BigDecimal c = changePct(oldV, newV);
        if (c == null) return oldV == null && newV == null ? "—" : "n/a";
        if (c.signum() == 0) return "No change";
        String tone = (c.signum() > 0) == higherIsWorse ? "bad" : "ok";
        return "<span class=\"chip " + tone + "\">" + (c.signum() > 0 ? "+" : "") + c.toPlainString() + "%</span>";
    }

    public static String renewalComparison(DocumentBranding brand, Company co, PolicyV old, PolicyV neu, BigDecimal oldYearly, BigDecimal newYearly, LocalDate today) {
        StringBuilder b = new StringBuilder(page("Renewal comparison " + neu.number(), brand));
        b.append(head(brand, co, "Insurance", "Renewal comparison", neu.insurer() + " · " + old.number() + (old.number().equals(neu.number()) ? "" : " → " + neu.number()), null));
        b.append("<table class=\"grid\" style=\"margin-top:12pt\"><thead><tr><th></th><th>Current term</th><th>Renewal</th><th class=\"n\">Change</th></tr></thead><tbody>");
        row(b, "Policy number", esc(old.number()), esc(neu.number()), "");
        row(b, "Cover", date(old.start()) + " to " + date(old.expiry()), date(neu.start()) + " to " + date(neu.expiry()), "");
        row(b, "Premium per payment", money(old.premium()) + " " + freq(old.frequency()), money(neu.premium()) + " " + freq(neu.frequency()), changeCell(old.premium(), neu.premium(), true));
        row(b, "Premium per year", money(oldYearly), money(newYearly), changeCell(oldYearly, newYearly, true));
        row(b, "Sum insured", money(old.sumInsured()), money(neu.sumInsured()), changeCell(old.sumInsured(), neu.sumInsured(), false));
        row(b, "Excess", money(old.excess()), money(neu.excess()), changeCell(old.excess(), neu.excess(), true));
        b.append("</tbody></table>");
        b.append("<div class=\"note\">Red means worse for the business (a higher premium or excess, or a lower sum insured). Check the insurer's wording for changes this table cannot show, such as exclusions and conditions.</div>");
        return b.append(foot(co, DocumentFormat.date(today))).toString();
    }
    private static void row(StringBuilder b, String label, String a, String c, String change) {
        b.append("<tr><td class=\"b\">").append(esc(label)).append("</td><td>").append(a).append("</td><td>").append(c).append("</td><td class=\"n\">").append(change).append("</td></tr>");
    }

    // ── 4. Claim pack ────────────────────────────────────────────────────────

    public static String claimPack(DocumentBranding brand, Company co, ClaimV c, List<String> assets, List<DocV> docs, List<EventV> events, LocalDate today) {
        StringBuilder b = new StringBuilder(page("Claim " + c.number(), brand));
        b.append(head(brand, co, "Insurance claim", "Claim " + c.number(), c.insurer() + " · policy " + c.policyNumber(), statusChip(c.status())));
        if (c.outsideTerm()) b.append("<div class=\"note\">The incident date is outside the dates of this policy. Check the policy before sending.</div>");
        b.append(facts("Type", esc(words(c.type())), "Date of incident", date(c.incidentDate()), "Where", dash(c.location()), "Reported by", dash(c.reporter()),
                "Insurer's reference", dash(c.insurerReference()), "Estimated loss", money(c.estimatedLoss()), "Claimed", money(c.submittedAmount()), "Submitted", date(c.submittedOn())));
        b.append(section("What happened")).append("<div>").append(esc(c.description()).replace("\n", "<br/>")).append("</div>");
        b.append(section("Items affected"));
        if (assets.isEmpty()) b.append("<div class=\"none\">None listed.</div>");
        else { b.append("<ul style=\"margin:0;padding-left:14pt\">"); for (String a : assets) b.append("<li>").append(esc(a)).append("</li>"); b.append("</ul>"); }
        if (c.approvedAmount() != null || c.settlement() != null || !blank(c.decisionReason())) {
            b.append(section("Insurer's decision"));
            b.append(facts("Approved", money(c.approvedAmount()), "Excess", money(c.excess()), "Paid by insurer", money(c.settlement()), "Date paid", date(c.settledOn())));
            if (!blank(c.decisionReason())) b.append("<div style=\"margin-top:5pt\">").append(esc(c.decisionReason())).append("</div>");
        }
        b.append(section("Documents on file"));
        if (docs.isEmpty()) b.append("<div class=\"none\">No documents attached yet.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th>Type</th><th>File</th></tr></thead><tbody>");
            for (DocV d : docs) b.append("<tr><td>").append(esc(words(d.type()))).append("</td><td>").append(esc(d.fileName())).append("</td></tr>");
            b.append("</tbody></table>");
        }
        b.append(section("History"));
        if (events.isEmpty()) b.append("<div class=\"none\">Nothing recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th>When</th><th>Who</th><th>What</th></tr></thead><tbody>");
            for (EventV e : events) b.append("<tr><td style=\"white-space:nowrap\">").append(esc(e.when())).append("</td><td>").append(dash(e.who())).append("</td><td>").append(esc(e.text())).append("</td></tr>");
            b.append("</tbody></table>");
        }
        return b.append(foot(co, DocumentFormat.date(today))).toString();
    }
}
