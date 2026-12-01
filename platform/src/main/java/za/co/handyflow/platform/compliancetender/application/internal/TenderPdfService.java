package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.application.internal.submission.TextSectionRenderer;
import static za.co.handyflow.platform.compliancetender.application.internal.submission.TextSectionRenderer.esc;
import za.co.handyflow.platform.compliancetender.dto.TenderPricingResponse;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPersonnel;
import za.co.handyflow.platform.compliancetender.domain.model.TenderRequirement;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPersonnelRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRequirementRepository;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * The tender document builder — "Tender Summary" PDF, generated from the
 * tender's current LIVE state (requirement matrix + referenced personnel,
 * both resolved fresh at generation time). Deliberately NOT built from a
 * frozen {@code TenderSubmissionSnapshot} — this is a working document a
 * consultant prints or shares while a tender is still being prepared, not
 * the audit record of what was actually submitted. A
 * snapshot-to-PDF variant (rendering exactly what a specific submission
 * contained, unaffected by later changes) is a natural, separate future
 * addition once there's a real need for it — not built speculatively here.
 * <p>
 * Drawn as HTML and printed with OpenHTMLtoPDF on PDFBox (the platform's shared route; iText was removed here under ADR-005 decision 4).
 * Keeps this platform's conventions: {@code InvoicePdfService}'s section structure and brand
 * palette, the confirmed {@code logoUrl} data-URI gotcha, and
 * {@code TenantNumberingFacade}-issued document numbers (the tender
 * already has one — {@link Tender#getTenderNumber()} — no separate PDF
 * numbering needed).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenderPdfService {

    private final TenderRepository tenderRepository;
    private final TenderRequirementRepository requirementRepository;
    private final TenderPersonnelRepository personnelRepository;
    private final TenantFacade tenantFacade;
    private final HrFacade hrFacade;
    private final TenderPricingService pricingService;

    /** The summary without pricing: what anyone who can read tenders may download. */
    public byte[] generateTenderSummaryPdf(TenantId tenantId, UUID tenderId) {
        return generateTenderSummaryPdf(tenantId, tenderId, false);
    }

    /**
     * With {@code includePricing}, adds the price schedule and how the price is built. Pricing is commercially sensitive, so the caller decides whether this person may
     * have it (see TenderController); nothing here widens access.
     */
    @Transactional(readOnly = true)
    public byte[] generateTenderSummaryPdf(TenantId tenantId, UUID tenderId, boolean includePricing) {
        Tender tender = tenderRepository.findByIdForTenant(tenantId, tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender", tenderId.toString()));
        List<TenderRequirement> requirements = requirementRepository.findByTender(tenantId, tenderId);
        List<TenderPersonnel> personnel = personnelRepository.findByTender(tenantId, tenderId);
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/><style>").append(css(tender)).append("</style></head><body>");
        addHeader(h, tender, tenant);
        addTenderDetails(h, tender);
        addRequirementMatrix(h, requirements);
        addPersonnel(h, tenantId, personnel);
        if (includePricing) addPricing(h, pricingService.getPricing(tenantId, tenderId));
        addFooter(h, includePricing);
        h.append("</body></html>");
        byte[] pdf = TextSectionRenderer.print(h.toString());
        log.info("Tender summary PDF generated tender={} requirements={} personnel={} tenant={}",
                tenderId, requirements.size(), personnel.size(), tenantId);
        return pdf;
    }

    private static String css(Tender tender) {
        return """
                @page { size: A4; margin: 36pt 36pt 44pt 36pt;
                  @bottom-left { content: %s; font-family: 'Liberation Sans', sans-serif; font-size: 8pt; color: #64748B; }
                  @bottom-right { content: "Page " counter(page) " of " counter(pages); font-family: 'Liberation Sans', sans-serif; font-size: 8pt; color: #64748B; } }
                body { font-family: 'Liberation Sans', Helvetica, sans-serif; font-size: 10pt; color: #0F172A; margin: 0; }
                table { border-collapse: collapse; width: 100%%; }
                p { margin: 0; }
                .bar { background: #1B3A6B; height: 6pt; }
                .head td { vertical-align: top; padding-top: 16pt; }
                .right { text-align: right; }
                .lbl { font-size: 8pt; font-weight: 700; color: #64748B; letter-spacing: 0.5pt; text-transform: uppercase; margin-bottom: 2pt; }
                .val { font-size: 11pt; }
                .h { font-size: 13pt; font-weight: 700; color: #1B3A6B; margin: 22pt 0 8pt 0; page-break-after: avoid; }
                .muted { font-size: 10pt; color: #64748B; }
                .grid { border: 0.5pt solid #E2E8F0; }
                .grid th { background: #F8FAFC; border: 0.5pt solid #E2E8F0; padding: 8pt; text-align: left; font-size: 8pt; color: #64748B; letter-spacing: 0.3pt; text-transform: uppercase; }
                .grid td { border: 0.5pt solid #E2E8F0; padding: 8pt; vertical-align: top; }
                .grid tr { page-break-inside: avoid; }
                .num { text-align: right; }
                .sec td { background: #F8FAFC; font-weight: 700; color: #1B3A6B; padding: 6pt; }
                .sum { width: 60%%; margin-top: 6pt; page-break-inside: avoid; }
                .sum td { border: 0.5pt solid #E2E8F0; padding: 6pt; }
                .rule { border-bottom: 1pt solid #E2E8F0; margin-top: 24pt; height: 1pt; }
                .fine { font-size: 8pt; color: #64748B; margin-top: 8pt; }
                """.formatted(TextSectionRenderer.cssString("Tender summary  ·  " + tender.getTenderNumber()));
    }

    private void addHeader(StringBuilder h, Tender tender, TenantDetails tenant) {
        h.append("<div class=\"bar\"></div><table class=\"head\"><tr><td style=\"width:50%\">");
        String logo = logoUri(tenant);
        if (logo != null) h.append("<img src=\"").append(logo).append("\" style=\"max-height:36pt;max-width:160pt\"/>");
        else h.append("<p style=\"font-size:16pt;font-weight:700;color:#1B3A6B\">").append(esc(tenant.companyName() != null ? tenant.companyName() : "")).append("</p>");
        h.append("</td><td class=\"right\"><p style=\"font-size:20pt;font-weight:700;color:#0D9488\">TENDER SUMMARY</p>")
                .append("<p style=\"font-size:12pt;font-weight:700\">").append(esc(tender.getTenderNumber())).append("</p>")
                .append("<p style=\"font-size:10pt;font-weight:700;color:").append(statusColor(tender.getStatus())).append("\">").append(esc(statusLabel(tender.getStatus()))).append("</p>")
                .append("</td></tr></table><div class=\"rule\" style=\"margin-top:10pt\"></div>");
    }

    private String logoUri(TenantDetails tenant) {
        if (tenant.logoUrl() == null || tenant.logoUrl().isBlank()) return null;
        try {
            return TextSectionRenderer.logoUri(decodeLogoBytes(tenant.logoUrl()));
        } catch (Exception ex) {
            log.warn("Could not load tenant logo tenant={}: {}", tenant.slug(), ex.getMessage());
            return null;
        }
    }

    // Confirmed gotcha (see the PDF generation skill): logoUrl is a data:
    // URI, not a real HTTP(S) URL — loading it as a URL directly fails.
    /**
     * The tenant's logo is stored as a {@code data:} URI by TenantService.uploadLogo, which is the only way it is written. Only that is decoded. A stored http(s) URL is
     * deliberately NOT fetched: the server must not make a network request to an address held in data (that is how server-side request forgery starts). The caller
     * already treats any failure here as "no logo".
     */
    byte[] decodeLogoBytes(String logoUrl) throws Exception {
        if (logoUrl.startsWith("data:")) {
            int commaIdx = logoUrl.indexOf(',');
            if (commaIdx < 0) throw new IllegalArgumentException("Malformed data URI");
            return java.util.Base64.getDecoder().decode(logoUrl.substring(commaIdx + 1));
        }
        throw new IllegalArgumentException("Only an uploaded logo is supported; a logo URL is never fetched");
    }

    private void addTenderDetails(StringBuilder h, Tender tender) {
        h.append("<p style=\"font-size:15pt;font-weight:700;margin-top:20pt\">").append(esc(tender.getName())).append("</p><table style=\"margin-top:10pt\">");
        detailRow(h, "Tender Authority", nvl(tender.getTenderAuthority()), "Authority Reference", nvl(tender.getAuthorityReferenceNumber()));
        detailRow(h, "Closing Date", formatDate(tender.getClosingDate()), "Briefing Date", formatDate(tender.getBriefingDate()));
        detailRow(h, "Estimated Value", formatZar(tender.getEstimatedValue()), "Required Class of Work", nvl(tender.getRequiredClassOfWork()));
        h.append("</table>");
    }

    private void detailRow(StringBuilder h, String l1, String v1, String l2, String v2) {
        h.append("<tr>");
        for (String[] c : new String[][]{{l1, v1}, {l2, v2}})
            h.append("<td style=\"width:50%;padding-bottom:10pt\"><p class=\"lbl\">").append(esc(c[0])).append("</p><p class=\"val\">").append(esc(c[1])).append("</p></td>");
        h.append("</tr>");
    }

    private void addRequirementMatrix(StringBuilder h, List<TenderRequirement> requirements) {
        h.append("<p class=\"h\">Requirement Matrix</p>");
        if (requirements.isEmpty()) { h.append("<p class=\"muted\">No requirements captured yet.</p>"); return; }
        h.append("<table class=\"grid\"><thead><tr><th style=\"width:60%\">Requirement</th><th>Source</th><th>Status</th></tr></thead><tbody>");
        for (TenderRequirement r : requirements) {
            h.append("<tr><td>").append(esc(nvl(r.getDescription()))).append("</td><td>").append(esc(nvl(r.getSource())))
                    .append("</td><td style=\"font-weight:700;font-size:9pt;color:").append(requirementStatusColor(r.getStatus())).append("\">").append(esc(r.getStatus())).append("</td></tr>");
        }
        h.append("</tbody></table>");
    }

    private void addPersonnel(StringBuilder h, TenantId tenantId, List<TenderPersonnel> personnel) {
        h.append("<p class=\"h\">Key Personnel</p>");
        if (personnel.isEmpty()) { h.append("<p class=\"muted\">No personnel added yet.</p>"); return; }
        h.append("<table class=\"grid\"><thead><tr><th style=\"width:40%\">Name</th><th>Employee No. / Organisation</th><th>Role on Tender</th></tr></thead><tbody>");
        for (TenderPersonnel p : personnel) {
            String name, second;
            if (p.isExternal()) {
                name = p.getExternalName();
                second = p.getExternalOrganisation() != null ? p.getExternalOrganisation() : p.getPersonType().toLowerCase();
            } else {
                var employee = hrFacade.findEmployeeById(tenantId, p.getEmployeeId()).orElse(null);
                name = employee != null ? employee.fullName() : "(employee record no longer available)";
                second = employee != null ? employee.employeeNumber() : "—";
            }
            h.append("<tr><td>").append(esc(nvl(name))).append("</td><td>").append(esc(nvl(second))).append("</td><td>").append(esc(nvl(p.getRole()))).append("</td></tr>");
        }
        h.append("</tbody></table>");
    }

    private void addPricing(StringBuilder h, TenderPricingResponse pricing) {
        h.append("<p class=\"h\">Price Schedule</p>");
        if (pricing.lines().isEmpty()) { h.append("<p class=\"muted\">No pricing has been entered yet.</p>"); return; }
        h.append("<table class=\"grid\"><thead><tr><th style=\"width:9%\">Ref</th><th>Description</th><th style=\"width:8%\">Unit</th><th class=\"num\" style=\"width:9%\">Qty</th><th class=\"num\" style=\"width:14%\">Unit cost</th><th class=\"num\" style=\"width:16%\">Total</th></tr></thead><tbody>");
        String section = null;
        for (TenderPricingResponse.LineResponse l : pricing.lines()) {
            if (!l.section().equals(section)) {
                section = l.section();
                h.append("<tr class=\"sec\"><td colspan=\"6\">").append(esc(section)).append("</td></tr>");
            }
            h.append("<tr><td>").append(esc(nvl(l.itemRef()))).append("</td><td>").append(esc(nvl(l.description()))).append("</td><td>").append(esc(nvl(l.unit())))
                    .append("</td><td class=\"num\">").append(esc(l.quantity().stripTrailingZeros().toPlainString()))
                    .append("</td><td class=\"num\">").append(esc(formatZar(l.unitCost()))).append("</td><td class=\"num\">").append(esc(formatZar(l.lineTotal()))).append("</td></tr>");
        }
        h.append("</tbody></table>");

        TenderPricingResponse.Settings st = pricing.settings();
        TenderPricingResponse.Breakdown b = pricing.breakdown();
        h.append("<p style=\"font-size:11pt;font-weight:700;color:#1B3A6B;margin-top:16pt\">How the price is built</p><table class=\"sum\">");
        summaryRow(h, "Direct cost", formatZar(b.directCost()), false);
        summaryRow(h, "Overhead " + pct(st.overheadPct()), formatZar(b.overhead()), false);
        summaryRow(h, "Contingency " + pct(st.contingencyPct()), formatZar(b.contingency()), false);
        summaryRow(h, "Profit " + pct(st.profitPct()), formatZar(b.profit()), false);
        summaryRow(h, "Price excluding VAT", formatZar(b.priceExVat()), true);
        summaryRow(h, st.vatApplies() ? "VAT " + pct(st.vatRatePct()) : "VAT (not added)", formatZar(b.vat()), false);
        summaryRow(h, "Price including VAT", formatZar(b.priceInclVat()), true);
        h.append("</table>");
    }

    private void summaryRow(StringBuilder h, String label, String value, boolean strong) {
        String w = strong ? "font-weight:700;" : "";
        h.append("<tr><td style=\"").append(w).append("\">").append(esc(label)).append("</td><td class=\"num\" style=\"").append(w).append("\">").append(esc(value)).append("</td></tr>");
    }

    private static String pct(BigDecimal v) {
        return (v == null ? "0" : v.stripTrailingZeros().toPlainString()) + "%";
    }

    private void addFooter(StringBuilder h, boolean includesPricing) {
        h.append("<div class=\"rule\"></div><p class=\"fine\">")
                .append(esc("This is a working document reflecting the tender's current status at the time of generation. It is a document/compliance readiness indicator, not a legal guarantee of tender eligibility."))
                .append("</p>");
        if (includesPricing) {
            h.append("<p class=\"fine\" style=\"color:#DC2626\">")
                    .append(esc("This copy contains the company's costs and margins. It is for internal use: do not send it to the tender authority."))
                    .append("</p>");
        }
    }

    private String statusLabel(String status) {
        return status.replace('_', ' ');
    }

    private String statusColor(String status) {
        return switch (status) {
            case "AWARDED" -> "#16A34A";
            case "UNSUCCESSFUL", "WITHDRAWN" -> "#DC2626";
            case "SUBMITTED", "CLARIFICATION", "SHORTLISTED", "NEGOTIATION" -> "#0D9488";
            default -> "#D97706";
        };
    }

    private String requirementStatusColor(String status) {
        return switch (status) {
            case "MET" -> "#16A34A";
            case "MISSING" -> "#DC2626";
            case "NOT_APPLICABLE" -> "#64748B";
            default -> "#D97706"; // PENDING_REVIEW
        };
    }

    private String nvl(String s) { return s != null && !s.isBlank() ? s : "—"; }

    private String formatDate(java.time.LocalDate date) {
        return date != null ? date.format(DateTimeFormatter.ofPattern("d MMMM yyyy")) : "—";
    }

    private String formatZar(BigDecimal value) {
        if (value == null) return "—";
        return "R " + String.format(java.util.Locale.US, "%,.2f", value.setScale(2, RoundingMode.HALF_UP));
    }
}
