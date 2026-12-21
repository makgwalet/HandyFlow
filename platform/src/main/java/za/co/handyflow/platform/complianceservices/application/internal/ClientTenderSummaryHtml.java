package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.Letterhead;
import za.co.handyflow.platform.complianceservices.dto.ClientTenderPricingResponse;

import java.math.BigDecimal;
import java.util.List;

import static za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.*;

/** The client tender summary: details, requirement matrix, key personnel and, only for the internal copy, the price schedule. */
final class ClientTenderSummaryHtml {
    private ClientTenderSummaryHtml() {}

    record Requirement(String description, String source, String status) {}
    record Person(String name, String employeeNumber, String role) {}
    record Print(Letterhead from, String clientName, String number, String name, String status, String authority, String authorityRef, String closing,
                 String briefing, String estimatedValue, String classOfWork, List<Requirement> requirements, List<Person> personnel,
                 ClientTenderPricingResponse pricing) {}

    static String html(Print p) {
        StringBuilder b = new StringBuilder(4096);
        b.append("<p class=\"muted\">Prepared for <span class=\"strong\">").append(e(p.clientName())).append("</span> · Status: <span class=\"strong\">")
         .append(e(nice(p.status()))).append("</span></p>");
        b.append("<h2 style=\"font-size:14pt;margin-top:6pt\">").append(e(p.name())).append("</h2>");
        b.append("<table class=\"grid\"><tr>").append(kv("Tender authority", p.authority())).append(kv("Authority reference", p.authorityRef())).append("</tr><tr>")
         .append(kv("Closing date", p.closing())).append(kv("Briefing date", p.briefing())).append("</tr><tr>")
         .append(kv("Estimated value", p.estimatedValue())).append(kv("Required class of work", p.classOfWork())).append("</tr></table>");

        b.append("<h2>Requirement matrix</h2>");
        if (p.requirements().isEmpty()) b.append("<p class=\"muted\">No requirements captured yet.</p>");
        else {
            b.append("<table class=\"t\"><tr><th>Requirement</th><th>Source</th><th>Status</th></tr>");
            for (Requirement r : p.requirements()) {
                b.append("<tr>").append(cell(r.description(), null)).append(cell(nice(r.source()), null))
                 .append("<td class=\"").append(statusClass(r.status())).append("\">").append(e(nice(r.status()))).append("</td></tr>");
            }
            b.append("</table>");
        }

        b.append("<h2>Key personnel</h2>");
        if (p.personnel().isEmpty()) b.append("<p class=\"muted\">No personnel added yet.</p>");
        else {
            b.append("<table class=\"t\"><tr><th>Name</th><th>Employee no.</th><th>Role on tender</th></tr>");
            for (Person x : p.personnel()) b.append("<tr>").append(cell(x.name(), null)).append(cell(nvl(x.employeeNumber()), null)).append(cell(x.role(), null)).append("</tr>");
            b.append("</table>");
        }

        if (p.pricing() != null) pricing(b, p.pricing());

        b.append("<div class=\"note\">This is a working document showing the tender's status when it was generated, prepared on behalf of ").append(e(p.clientName()))
         .append(". It is a readiness indicator, not a guarantee that the client is eligible for the tender.</div>");
        if (p.pricing() != null) b.append("<div class=\"note red\">This copy contains costs and margins. It is for internal use: do not send it to the client or the tender authority.</div>");
        return b.toString();
    }

    private static void pricing(StringBuilder b, ClientTenderPricingResponse pr) {
        b.append("<h2>Price schedule</h2>");
        if (pr.lines().isEmpty()) { b.append("<p class=\"muted\">No pricing has been entered yet.</p>"); return; }
        b.append("<table class=\"t\"><tr><th>Ref</th><th>Description</th><th>Unit</th><th class=\"num\">Qty</th><th class=\"num\">Unit cost</th><th class=\"num\">Total</th></tr>");
        String section = null;
        for (ClientTenderPricingResponse.LineResponse l : pr.lines()) {
            if (!java.util.Objects.equals(l.section(), section)) { section = l.section(); b.append("<tr class=\"sec\"><td colspan=\"6\">").append(e(nvl(section))).append("</td></tr>"); }
            b.append("<tr>").append(cell(l.itemRef(), null)).append(cell(l.description(), null)).append(cell(l.unit(), null))
             .append(cell(l.quantity() == null ? "—" : l.quantity().stripTrailingZeros().toPlainString(), "num"))
             .append(cell(money(l.unitCost()), "num")).append(cell(money(l.lineTotal()), "num")).append("</tr>");
        }
        b.append("</table>");
        ClientTenderPricingResponse.Settings st = pr.settings();
        ClientTenderPricingResponse.Breakdown br = pr.breakdown();
        b.append("<h2>How the price is built</h2><table class=\"sum\">");
        row(b, "Direct cost", br.directCost(), false);
        row(b, "Overhead " + pct(st.overheadPct()), br.overhead(), false);
        row(b, "Contingency " + pct(st.contingencyPct()), br.contingency(), false);
        row(b, "Profit " + pct(st.profitPct()), br.profit(), false);
        row(b, "Price excluding VAT", br.priceExVat(), true);
        row(b, st.vatApplies() ? "VAT " + pct(st.vatRatePct()) : "VAT (not added)", br.vat(), false);
        row(b, "Price including VAT", br.priceInclVat(), true);
        b.append("</table>");
    }

    private static void row(StringBuilder b, String label, BigDecimal v, boolean strong) {
        b.append("<tr").append(strong ? " class=\"tot\"" : "").append("><td>").append(e(label)).append("</td><td class=\"right\">").append(e(money(v))).append("</td></tr>");
    }

    private static String pct(BigDecimal v) { return (v == null ? "0" : v.stripTrailingZeros().toPlainString()) + "%"; }

    static String statusClass(String status) {
        if (status == null) return "warn";
        return switch (status) { case "MET" -> "ok"; case "MISSING" -> "bad"; case "NOT_APPLICABLE" -> "grey"; default -> "warn"; };
    }
}
