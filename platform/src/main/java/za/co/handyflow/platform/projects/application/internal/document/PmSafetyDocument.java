package za.co.handyflow.platform.projects.application.internal.document;

import za.co.handyflow.platform.projects.application.internal.document.PmDocKit.Chip;
import za.co.handyflow.platform.projects.application.internal.document.PmDocKit.Tone;
import za.co.handyflow.platform.projects.application.internal.document.PmDocModels.*;
import za.co.handyflow.platform.projects.dto.PermitDtos;
import za.co.handyflow.platform.projects.dto.SafetyDtos;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.time.ZonedDateTime;
import java.util.List;

import static za.co.handyflow.platform.projects.application.internal.document.PmDocKit.*;

/** Health and safety register: incidents, permits to work, site inductions, toolbox talks. Landscape A4. */
public final class PmSafetyDocument {

    private PmSafetyDocument() {}

    public static String register(DocumentBranding brand, Company co, ProjectInfo p, SafetyDtos.Overview safety,
                                  PermitDtos.Overview permits, ZonedDateTime now) {
        SafetyDtos.Summary s = safety.summary();
        PermitDtos.Summary ps = permits.summary();
        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Health and safety", "Safety Register", p.number() + " · " + p.name(),
                List.of(new Chip("As at " + DocumentFormat.shortDate(now.toLocalDate()), Tone.NEUTRAL),
                        s.open() == 0 ? new Chip("No open incidents", Tone.OK) : new Chip(s.open() + " open", Tone.WARN))));
        b.append(facts(List.of(new Fact("Client", p.clientName()), new Fact("Site", p.siteAddress()),
                new Fact("Contract", p.contractRef()), new Fact("Project manager", p.managerName()))));
        b.append(tiles(List.of(
                new Tile("Incidents", String.valueOf(s.incidents()), s.open() + " open", s.open() > 0 ? Tone.WARN : Tone.OK),
                new Tile("Lost time", String.valueOf(s.lostTime()), s.totalDaysLost() + " days lost", s.lostTime() > 0 ? Tone.BAD : Tone.OK),
                new Tile("Not reported", String.valueOf(s.reportableNotReported()), "Reportable, no report date", s.reportableNotReported() > 0 ? Tone.BAD : Tone.OK),
                new Tile("Open actions", String.valueOf(s.openActions()), "Corrective actions", s.openActions() > 0 ? Tone.WARN : Tone.OK),
                new Tile("Permits", String.valueOf(ps.activePermits()), ps.expiredPermits() + " past their end date", ps.expiredPermits() > 0 ? Tone.BAD : Tone.OK),
                new Tile("Inductions", String.valueOf(ps.inductedPeople()), ps.inductionsExpired() + " lapsed", ps.inductionsExpired() > 0 ? Tone.BAD : Tone.OK))));

        b.append(section("01", "Incidents", String.valueOf(safety.incidents().size())));
        if (safety.incidents().isEmpty()) b.append("<div class=\"none\">No incidents recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:7%\">No.</th><th style=\"width:9%\">Date</th><th style=\"width:11%\">Type</th>"
                    + "<th style=\"width:32%\">What happened</th><th style=\"width:12%\">Person</th><th class=\"n\" style=\"width:6%\">Days lost</th>"
                    + "<th style=\"width:11%\">Reported</th><th style=\"width:12%\">Status</th></tr></thead><tbody>");
            for (SafetyDtos.IncidentView i : safety.incidents()) {
                b.append("<tr><td class=\"b nowrap\">").append(esc(i.label())).append("</td><td class=\"nowrap\">")
                        .append(esc(DocumentFormat.shortDate(i.occurredOn()))).append("</td><td>").append(esc(titleWords(i.incidentType())))
                        .append("</td><td><div class=\"d\">").append(esc(orDash(i.description()))).append("</div>");
                if (!blank(i.rootCause())) b.append("<div class=\"small\">Root cause: ").append(esc(i.rootCause())).append("</div>");
                if (i.openActions() > 0) b.append("<div class=\"small\">").append(i.openActions()).append(" corrective action(s) open</div>");
                b.append("</td><td>").append(esc(orDash(i.injuredName()))).append("</td><td class=\"n\">").append(i.daysLost())
                        .append("</td><td>").append(i.reportable()
                                ? (i.reportedOn() == null ? "<span class=\"b\">Due, not reported</span>" : esc(DocumentFormat.shortDate(i.reportedOn())))
                                : "Not reportable")
                        .append("</td><td>").append(esc(titleWords(i.status()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(section("02", "Permits to work", String.valueOf(permits.permits().size())));
        if (permits.permits().isEmpty()) b.append("<div class=\"none\">No permits recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:8%\">No.</th><th style=\"width:13%\">Type</th><th style=\"width:30%\">Work</th>"
                    + "<th style=\"width:16%\">Holder</th><th style=\"width:11%\">From</th><th style=\"width:11%\">Until</th><th style=\"width:11%\">State</th></tr></thead><tbody>");
            for (PermitDtos.PermitView v : permits.permits()) {
                b.append("<tr><td class=\"b nowrap\">").append(esc(v.label())).append("</td><td>").append(esc(titleWords(v.permitType())))
                        .append("</td><td>").append(esc(orDash(v.description()))).append("</td><td>").append(esc(orDash(v.holderName())))
                        .append("</td><td class=\"nowrap\">").append(v.validFrom() == null ? "—" : esc(DocumentFormat.shortDate(v.validFrom())))
                        .append("</td><td class=\"nowrap\">").append(v.validUntil() == null ? "—" : esc(DocumentFormat.shortDate(v.validUntil())))
                        .append("</td><td>").append("EXPIRED".equals(v.state()) ? "<span class=\"b\">Expired</span>" : esc(titleWords(v.state())))
                        .append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(section("03", "Site inductions", String.valueOf(permits.inductions().size())));
        if (permits.inductions().isEmpty()) b.append("<div class=\"none\">No inductions recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:24%\">Person</th><th style=\"width:22%\">Company</th><th style=\"width:12%\">Inducted</th>"
                    + "<th style=\"width:12%\">Valid until</th><th style=\"width:18%\">Inducted by</th><th style=\"width:12%\">State</th></tr></thead><tbody>");
            for (PermitDtos.InductionView v : permits.inductions()) {
                b.append("<tr><td>").append(esc(v.personName())).append("</td><td>").append(esc(orDash(v.company())))
                        .append("</td><td class=\"nowrap\">").append(esc(DocumentFormat.shortDate(v.inductedOn())))
                        .append("</td><td class=\"nowrap\">").append(v.validUntil() == null ? "No expiry" : esc(DocumentFormat.shortDate(v.validUntil())))
                        .append("</td><td>").append(esc(orDash(v.inductedBy()))).append("</td><td>")
                        .append("EXPIRED".equals(v.state()) ? "<span class=\"b\">Lapsed</span>" : "EXPIRING".equals(v.state()) ? "Running out" : "Valid")
                        .append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(section("04", "Toolbox talks", String.valueOf(safety.talks().size())));
        if (safety.talks().isEmpty()) b.append("<div class=\"none\">No toolbox talks recorded.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:11%\">Date</th><th style=\"width:45%\">Topic</th><th style=\"width:20%\">Presenter</th>"
                    + "<th class=\"n\" style=\"width:10%\">Attended</th><th style=\"width:14%\">Recorded by</th></tr></thead><tbody>");
            for (SafetyDtos.TalkView t : safety.talks()) {
                b.append("<tr><td class=\"nowrap\">").append(esc(DocumentFormat.shortDate(t.talkDate()))).append("</td><td>").append(esc(t.topic()))
                        .append("</td><td>").append(esc(orDash(t.presenter()))).append("</td><td class=\"n\">").append(t.attendeeCount())
                        .append("</td><td>").append(esc(orDash(t.createdByName()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(signatures("Review", "Register reviewed by the persons below on the date shown.",
                List.of(new Signatory("Project manager", p.managerName(), null, null),
                        new Signatory("Health and safety officer", null, null, null))));

        String fp = fingerprint("SAFETY", p.number(), safety.incidents().size(), permits.permits().size(), permits.inductions().size(), safety.talks().size());
        String ref = p.number() + " Safety register";
        return page("Safety register " + p.number(), brand, true, ref + " · " + p.name(),
                footer(co.footerLine(), ref, PmDocuments.issued(now), fp), null, b.toString());
    }

    private static String titleWords(String s) {
        if (blank(s)) return "—";
        String t = s.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
}
