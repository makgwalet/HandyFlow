package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.projects.application.internal.document.PmDocuments;
import za.co.handyflow.platform.projects.application.internal.document.PmLetterhead;
import za.co.handyflow.platform.projects.dto.ReportResponse;
import za.co.handyflow.platform.projects.dto.ReportResponse.ProjectRow;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

/** The portfolio report as CSV (one row per project) or an A4 landscape PDF (see {@link PmDocuments#portfolio}). */
@Component
@RequiredArgsConstructor
public class ProjectReportExporter {

    private final PmLetterhead letterhead;
    private final DocumentRenderer renderer;



    // ── CSV ──────────────────────────────────────────────────────────────────

    public byte[] csv(ReportResponse r) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append(String.join(",", "Project", "Name", "Client", "Type", "Status", "Health", "Start", "End", "Baseline end", "Completed",
                "On time", "Finish variance (days)", "Contract value", "Budget", "Actual cost", "Forecast at completion", "Margin", "Margin %", "Margin basis")).append("\r\n");
        for (ProjectRow p : r.projects()) {
            sb.append(String.join(",", esc(p.projectNumber()), esc(p.name()), esc(p.clientName()), esc(p.projectType()), p.status(), p.health(),
                    s(p.startDate()), s(p.endDate()), s(p.baselineEnd()), s(p.completedOn()),
                    p.onTime() == null ? "" : p.onTime() ? "yes" : "no", s(p.finishVarianceDays()),
                    num(p.contractValue()), num(p.budget()), num(p.actual()), num(p.forecast()), num(p.margin()), s(p.marginPct()),
                    p.margin() == null ? (p.costVisible() ? "" : "cost not visible") : p.forecastMargin() ? "forecast" : "actual")).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String esc(String v) {
        if (v == null) return "";
        String s = v.startsWith("=") || v.startsWith("+") || v.startsWith("-") || v.startsWith("@") ? "'" + v : v;   // no formula injection
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
    private static String s(Object o) { return o == null ? "" : o.toString(); }
    private static String num(BigDecimal v) { return v == null ? "" : v.setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    // ── PDF ──────────────────────────────────────────────────────────────────

    /** The portfolio report on the tenant's letterhead (A4 landscape), printed by the shared HTML renderer. */
    public byte[] pdf(ReportResponse r) {
        var lh = letterhead.forTenant(TenantId.of(UUID.fromString(TenantContext.getTenantId())));
        String html = PmDocuments.portfolio(lh.brand(), lh.company(), r, ZonedDateTime.now(ZoneId.of("Africa/Johannesburg")));
        return renderer.pdf(PmPdfService.TEMPLATE, Map.of("html", html));
    }

    static String zar(BigDecimal v) {
        if (v == null) return "R 0.00";
        BigDecimal x = v.setScale(2, RoundingMode.HALF_UP);
        return (x.signum() < 0 ? "-R " : "R ") + String.format(java.util.Locale.US, "%,.2f", x.abs());
    }
}
