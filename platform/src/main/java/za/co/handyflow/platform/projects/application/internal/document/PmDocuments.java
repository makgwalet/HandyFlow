package za.co.handyflow.platform.projects.application.internal.document;

import za.co.handyflow.platform.projects.application.internal.document.PmDocKit.Chip;
import za.co.handyflow.platform.projects.application.internal.document.PmDocKit.Tone;
import za.co.handyflow.platform.projects.application.internal.document.PmDocModels.*;
import za.co.handyflow.platform.projects.application.internal.DiaryRules;
import za.co.handyflow.platform.projects.dto.ReportResponse;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

import static za.co.handyflow.platform.projects.application.internal.document.PmDocKit.*;

/**
 * Builds the HTML of every Projects document from plain inputs. Pure: no Spring, no database, no clock (the issue time
 * is passed in), so the layout rules are unit-tested and a sample can be printed without the application.
 *
 * <ul>
 *   <li>Risk register (A4 landscape): tiles, 5 × 5 heat map, rating key, open risks by score, closed risks.</li>
 *   <li>Daily site diary: conditions, labour, work, progress, delays, health and safety, plant, visitors, record trail.</li>
 *   <li>Snag list: tiles, outstanding items grouped by location with a tick box for the walk-through, resolved items.</li>
 *   <li>Variation order (change order): description, reason, cost breakdown, time impact, approval record.</li>
 *   <li>Portfolio report (A4 landscape): KPI tiles, projects table, by client, by type.</li>
 * </ul>
 */
public final class PmDocuments {

    private PmDocuments() {}

    static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);

    // ═════════════════════════════════════════════════════════════════════════
    // Risk register
    // ═════════════════════════════════════════════════════════════════════════

    private static final String[] LIKELIHOOD = {"", "Rare", "Unlikely", "Possible", "Likely", "Almost certain"};
    private static final String[] CONSEQUENCE = {"", "Insignificant", "Minor", "Moderate", "Major", "Severe"};

    public static String riskRegister(DocumentBranding brand, Company co, ProjectInfo p, List<Risk> risks, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        List<Risk> open = risks.stream().filter(PmDocuments::isOpenRisk)
                .sorted(Comparator.comparingInt(PmDocuments::score).reversed()
                        .thenComparing(r -> r.number() == null ? "" : r.number()))
                .toList();
        List<Risk> other = risks.stream().filter(r -> !isOpenRisk(r))
                .sorted(Comparator.comparing((Risk r) -> r.number() == null ? "" : r.number())).toList();

        long high = open.stream().filter(r -> "RED".equals(ratingOf(r))).count();
        long medium = open.stream().filter(r -> "AMBER".equals(ratingOf(r))).count();
        long low = open.size() - high - medium;
        long ohs = open.stream().filter(Risk::ohs).count();
        long overdue = open.stream().filter(r -> r.reviewDate() != null && r.reviewDate().isBefore(today)).count();

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Project risk management", "Risk Register", projectLine(p),
                List.of(new Chip("As at " + DocumentFormat.shortDate(today), Tone.NEUTRAL))));
        b.append(facts(List.of(new Fact("Client", p.clientName()), new Fact("Site", p.siteAddress()),
                new Fact("Contract", p.contractRef()), new Fact("Project manager", p.managerName()),
                new Fact("Risks on register", String.valueOf(risks.size())))));

        b.append(tiles(List.of(
                new Tile("Open risks", String.valueOf(open.size()), other.size() + " closed, mitigated or accepted", Tone.INFO),
                new Tile("High", String.valueOf(high), "Score 15–25 · act now", high > 0 ? Tone.BAD : Tone.OK),
                new Tile("Medium", String.valueOf(medium), "Score 9–14 · manage", medium > 0 ? Tone.WARN : Tone.OK),
                new Tile("Low", String.valueOf(low), "Score 1–8 · monitor", Tone.OK),
                new Tile("Health and safety", String.valueOf(ohs), "Open OHS Act hazards", ohs > 0 ? Tone.WARN : Tone.NEUTRAL),
                new Tile("Reviews overdue", String.valueOf(overdue), "Past their review date", overdue > 0 ? Tone.BAD : Tone.OK))));

        // Heat map + rating key + top risks, side by side.
        b.append(section("01", "Risk profile", "Open risks by likelihood and consequence"));
        b.append("<table class=\"keep\" style=\"margin-top:6pt\"><tr><td style=\"width:34%\">").append(heatMap(open)).append("</td>");
        b.append("<td style=\"width:30%;padding-left:14pt\"><div class=\"lbl\">How risks are rated</div>");
        b.append("<table class=\"kv\" style=\"margin-top:2pt\">");
        b.append("<tr><td class=\"k\">Score</td><td class=\"v\" style=\"text-align:left\">Likelihood × consequence (1–25)</td></tr>");
        b.append("<tr><td class=\"k\">High</td><td class=\"v\" style=\"text-align:left\">").append(chip("15–25", Tone.BAD, false)).append(" act now, escalate</td></tr>");
        b.append("<tr><td class=\"k\">Medium</td><td class=\"v\" style=\"text-align:left\">").append(chip("9–14", Tone.WARN, false)).append(" manage, assign controls</td></tr>");
        b.append("<tr><td class=\"k\">Low</td><td class=\"v\" style=\"text-align:left\">").append(chip("1–8", Tone.OK, false)).append(" monitor at review</td></tr>");
        b.append("</table><div class=\"small\" style=\"margin-top:5pt\">Likelihood: 1 Rare · 2 Unlikely · 3 Possible · 4 Likely · 5 Almost certain.<br/>"
                + "Consequence: 1 Insignificant · 2 Minor · 3 Moderate · 4 Major · 5 Severe.</div></td>");
        b.append("<td style=\"padding-left:14pt\"><div class=\"lbl\">Highest open risks</div>");
        if (open.isEmpty()) b.append("<div class=\"none\">No open risks.</div>");
        else {
            b.append("<table class=\"kv\">");
            for (Risk r : open.subList(0, Math.min(5, open.size()))) {
                b.append("<tr><td class=\"k\" style=\"width:78%;color:#0F172A\">").append(esc(orDash(r.number()))).append(" · ")
                        .append(esc(r.title())).append("</td><td class=\"v\">").append(scoreBox(r)).append("</td></tr>");
            }
            b.append("</table>");
        }
        b.append("</td></tr></table>");

        b.append(section("02", "Open risks", open.size() + " · highest score first"));
        if (open.isEmpty()) b.append("<div class=\"none\">No open risks are recorded on this project.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:5%\">Ref</th><th style=\"width:25%\">Risk</th>"
                    + "<th style=\"width:10%\">Owner</th><th class=\"c\" style=\"width:4%\">L</th><th class=\"c\" style=\"width:4%\">C</th>"
                    + "<th class=\"c\" style=\"width:6%\">Score</th><th style=\"width:29%\">Response and controls</th>"
                    + "<th style=\"width:8%\">Review</th><th style=\"width:9%\">Status</th></tr></thead><tbody>");
            for (Risk r : open) {
                boolean late = r.reviewDate() != null && r.reviewDate().isBefore(today);
                b.append("<tr><td class=\"b nowrap\">").append(esc(orDash(r.number()))).append("</td>");
                b.append("<td><div class=\"d\">").append(esc(r.title())).append("</div>");
                if (!blank(r.description())) b.append("<div class=\"s\">").append(esc(r.description())).append("</div>");
                b.append("<div class=\"s\">").append(esc(blank(r.category()) ? "Uncategorised" : titleCase(r.category())));
                if (r.ohs()) b.append(" &#160;").append(chip("OHS", Tone.WARN, false));
                b.append("</div></td>");
                b.append("<td>").append(esc(orDash(r.ownerName()))).append("</td>");
                b.append("<td class=\"c\">").append(r.probability()).append("</td><td class=\"c\">").append(r.impact()).append("</td>");
                b.append("<td class=\"c\">").append(scoreBox(r)).append("</td>");
                b.append("<td>").append(blank(r.mitigation()) ? "<span class=\"late\">No response recorded</span>" : esc(r.mitigation())).append("</td>");
                b.append("<td class=\"nowrap").append(late ? " late" : "").append("\">")
                        .append(r.reviewDate() == null ? "—" : esc(DocumentFormat.shortDate(r.reviewDate()))).append("</td>");
                b.append("<td>").append(chip(riskStatusLabel(r.status()), riskStatusTone(r.status()), false)).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        if (!other.isEmpty()) {
            b.append(section("03", "Closed, mitigated and accepted risks", String.valueOf(other.size())));
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:6%\">Ref</th><th style=\"width:40%\">Risk</th>"
                    + "<th style=\"width:12%\">Owner</th><th class=\"c\" style=\"width:7%\">Score</th><th style=\"width:20%\">Response</th>"
                    + "<th style=\"width:15%\">Status</th></tr></thead><tbody>");
            for (Risk r : other) {
                b.append("<tr><td class=\"b nowrap\">").append(esc(orDash(r.number()))).append("</td><td><div class=\"d\">")
                        .append(esc(r.title())).append("</div></td><td>").append(esc(orDash(r.ownerName()))).append("</td><td class=\"c\">")
                        .append(scoreBox(r)).append("</td><td>").append(esc(orDash(r.mitigation()))).append("</td><td>")
                        .append(chip(riskStatusLabel(r.status()), riskStatusTone(r.status()), false)).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        List<Signatory> sigs = new ArrayList<>();
        sigs.add(new Signatory("Prepared by · Project manager", p.managerName(), null, null));
        if (ohs > 0) sigs.add(new Signatory("Reviewed by · Construction H&S officer", null, null, null));
        sigs.add(new Signatory("Accepted by · Client / principal agent", null, null, null));
        b.append(signatures("Review and acceptance", "Reviewed as the current risk register for this project. Risks are re-assessed at least monthly, "
                + "and whenever scope, method or site conditions change.", sigs));

        String fp = fingerprint("RISK", p.number(), risks.size(), risks.stream()
                .map(r -> r.number() + r.probability() + r.impact() + r.status() + r.updatedAt()).collect(Collectors.joining()));
        String ref = p.number() + " Risk register";
        return page("Risk register " + p.number(), brand, true, ref + " · " + p.name(),
                footer(co.footerLine(), ref, issued(now), fp), null, b.toString());
    }

    static boolean isOpenRisk(Risk r) { return "OPEN".equals(r.status()); }

    static int score(Risk r) { return r.probability() * r.impact(); }

    /** RED 15–25, AMBER 9–14, GREEN 1–8 — recomputed from the score so the page always agrees with itself. */
    static String ratingOf(Risk r) {
        int s = score(r);
        return s >= 15 ? "RED" : s >= 9 ? "AMBER" : "GREEN";
    }

    private static String scoreBox(Risk r) {
        String rating = ratingOf(r);
        String tone = "RED".equals(rating) ? "bad" : "AMBER".equals(rating) ? "warn" : "ok";
        return "<span class=\"score tone-" + tone + "\">" + score(r) + "</span>";
    }

    /** Counts of open risks per likelihood (rows 5→1) × consequence (columns 1→5), each cell coloured by its score. */
    static int[][] heatCounts(List<Risk> open) {
        int[][] c = new int[6][6];
        for (Risk r : open) {
            int l = Math.max(1, Math.min(5, r.probability())), i = Math.max(1, Math.min(5, r.impact()));
            c[l][i]++;
        }
        return c;
    }

    private static String heatMap(List<Risk> open) {
        int[][] c = heatCounts(open);
        StringBuilder h = new StringBuilder("<table class=\"heat\">");
        for (int l = 5; l >= 1; l--) {
            h.append("<tr><td class=\"ax\">").append(l).append("</td>");
            for (int i = 1; i <= 5; i++) {
                int s = l * i;
                String band = s >= 15 ? "h-r" : s >= 9 ? "h-a" : "h-g";
                h.append("<td class=\"").append(band).append(c[l][i] == 0 ? " h-0" : "").append("\">")
                        .append(c[l][i] == 0 ? "0" : String.valueOf(c[l][i])).append("</td>");
            }
            h.append("</tr>");
        }
        h.append("<tr><td class=\"ax\"></td>");
        for (int i = 1; i <= 5; i++) h.append("<td class=\"ax\">").append(i).append("</td>");
        h.append("</tr></table>");
        h.append("<div class=\"small\" style=\"margin-top:2pt\">Rows: likelihood 5 (top) to 1 · Columns: consequence 1 to 5</div>");
        return h.toString();
    }

    static String riskStatusLabel(String s) {
        return switch (s == null ? "" : s) {
            case "OPEN" -> "Open";
            case "MITIGATED" -> "Mitigated";
            case "ACCEPTED" -> "Accepted";
            case "CLOSED" -> "Closed";
            default -> titleCase(s);
        };
    }

    private static Tone riskStatusTone(String s) {
        return switch (s == null ? "" : s) {
            case "OPEN" -> Tone.INFO;
            case "MITIGATED" -> Tone.OK;
            default -> Tone.NEUTRAL;
        };
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Daily site diary
    // ═════════════════════════════════════════════════════════════════════════

    public static String siteDiary(DocumentBranding brand, Company co, ProjectInfo p, Diary d, ZonedDateTime now) {
        String day = d.date().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + DocumentFormat.date(d.date());
        boolean amended = wasAmended(d.createdAt(), d.updatedAt());
        boolean incident = !blank(d.incidents());

        List<Chip> chips = new ArrayList<>();
        chips.add(incident ? new Chip("Incident reported", Tone.BAD) : new Chip("No incidents", Tone.OK));
        if (amended) chips.add(new Chip("Amended", Tone.WARN));

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Site records", "Daily Site Diary", p.number() + " · " + day, chips));
        b.append(facts(List.of(new Fact("Date", DocumentFormat.shortDate(d.date())),
                new Fact("Weather", blank(d.weather()) ? null : titleCase(d.weather())),
                new Fact("Temperature", d.tempCelsius() == null ? null : DocumentFormat.qty(d.tempCelsius()) + " °C"),
                new Fact("Labour on site", labourText(d.workersPresent(), d.workersPlanned())),
                new Fact("Recorded by", d.recordedBy()))));

        b.append(fieldGrid(List.of(new Fact("Project", p.name()), new Fact("Client", p.clientName()),
                new Fact("Site", p.siteAddress()), new Fact("Contract", p.contractRef())), 4));

        if (d.workersPlanned() != null && d.workersPlanned() > 0) {
            int pct = labourPct(d.workersPresent(), d.workersPlanned());
            Tone t = pct >= 90 ? Tone.OK : pct >= 70 ? Tone.WARN : Tone.BAD;
            b.append("<table style=\"margin-top:8pt\" class=\"keep\"><tr><td style=\"width:22%\"><div class=\"lbl\">Labour against plan</div>"
                    + "<div class=\"b ink-").append(t.css()).append("\" style=\"font-size:11pt\">").append(pct).append("%</div></td><td style=\"vertical-align:middle\">")
                    .append(gauge(pct, t)).append("<div class=\"small\">").append(d.workersPresent()).append(" of ")
                    .append(d.workersPlanned()).append(" planned workers on site</div></td></tr></table>");
        }

        List<DiaryRules.Trade> trades = DiaryRules.trades(d.labourByTrade());
        if (trades != null && !trades.isEmpty()) {
            b.append("<table class=\"grid keep\" style=\"margin-top:8pt;width:60%\"><thead><tr><th>Labour by trade</th><th class=\"n\" style=\"width:20%\">On site</th></tr></thead><tbody>");
            for (DiaryRules.Trade t : trades) b.append("<tr><td>").append(esc(t.name())).append("</td><td class=\"n\">").append(t.count()).append("</td></tr>");
            b.append("<tr class=\"total\"><td>Total</td><td class=\"n\">").append(DiaryRules.tradeTotal(d.labourByTrade())).append("</td></tr></tbody></table>");
        }
        b.append(section("01", "Work carried out", null)).append(proseOr(d.workDescription(), "No work recorded for this day."));
        b.append(section("02", "Progress", null)).append(proseOr(d.progressNotes(), "No progress notes recorded."));
        b.append(section("03", "Delays, issues and non-conformances", null));
        if (d.lostHours() != null && d.lostHours().signum() > 0) {
            b.append("<div class=\"panel\" style=\"border-left-color:#B54708;margin-bottom:4pt\"><span class=\"b\">")
                    .append(esc(DocumentFormat.qty(d.lostHours()))).append(" working hours lost</span> · cause: ")
                    .append(esc(blank(d.delayCause()) ? "not stated" : titleCase(d.delayCause()))).append("</div>");
        }
        b.append(proseOr(d.issues(), "None recorded."));
        b.append(section("04", "Health and safety", null));
        b.append("<table class=\"keep\"><tr><td style=\"width:50%;padding-right:12pt\"><div class=\"lbl\">Incidents and near misses</div>");
        b.append(incident ? "<div class=\"panel\" style=\"border-left-color:#D92D20;background:#FEF6F5\">" + prose(d.incidents()) + "</div>"
                : "<div class=\"none\">No incidents or near misses reported.</div>");
        b.append("</td><td><div class=\"lbl\">Toolbox talk</div>").append(proseOr(d.toolboxTopic(), "No toolbox talk recorded."))
                .append("</td></tr></table>");
        b.append(section("05", "Plant and equipment", null)).append(proseOr(d.equipmentNotes(), "None recorded."));
        b.append(section("06", "Visitors to site", null)).append(proseOr(d.visitorNames(), "No visitors recorded."));
        if (!blank(d.deliveries())) b.append(section("07", "Deliveries received", null)).append(prose(d.deliveries()));
        if (!blank(d.instructions())) b.append(section(blank(d.deliveries()) ? "07" : "08", "Instructions received", "From the client or principal agent")).append(prose(d.instructions()));

        b.append("<div class=\"foot-note\">First recorded ").append(esc(stamp(d.createdAt())))
                .append(blank(d.recordedBy()) ? "" : " by " + esc(d.recordedBy()));
        if (amended) b.append(" · last changed ").append(esc(stamp(d.updatedAt())));
        b.append("</div>");

        b.append(signatures("Sign-off", "We confirm that this is a true record of the work, labour and conditions on site on " + day + ".",
                List.of(new Signatory("Site supervisor", d.recordedBy(), null, null),
                        new Signatory("Contractor's project manager", p.managerName(), null, null),
                        new Signatory("Client's representative", null, null, null))));

        String fp = fingerprint("DIARY", p.number(), d.date(), d.workersPresent(), d.workDescription(), d.progressNotes(),
                d.issues(), d.incidents(), d.toolboxTopic(), d.equipmentNotes(), d.visitorNames(), d.updatedAt(),
                d.lostHours(), d.delayCause(), d.labourByTrade(), d.deliveries(), d.instructions());
        String ref = p.number() + " Site diary " + d.date();
        return page("Site diary " + d.date(), brand, false, ref + " · " + p.name(),
                footer(co.footerLine(), ref, issued(now), fp), null, b.toString());
    }

    /** Changed more than 15 minutes after it was first saved. */
    static boolean wasAmended(Instant created, Instant updated) {
        return created != null && updated != null && Duration.between(created, updated).toMinutes() > 15;
    }

    static String labourText(int present, Integer planned) {
        return planned == null || planned <= 0 ? present + " workers" : present + " of " + planned + " planned";
    }

    static int labourPct(int present, Integer planned) {
        if (planned == null || planned <= 0) return 0;
        return (int) Math.round(present * 100.0 / planned);
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Snag list
    // ═════════════════════════════════════════════════════════════════════════

    private static final List<String> SEVERITY_ORDER = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");

    public static String snagList(DocumentBranding brand, Company co, ProjectInfo p, List<Snag> snags, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        List<Snag> outstanding = snags.stream().filter(PmDocuments::outstanding).toList();
        List<Snag> resolved = snags.stream().filter(s -> !outstanding(s))
                .sorted(Comparator.comparing(Snag::number)).toList();
        long inProgress = snags.stream().filter(s -> "IN_PROGRESS".equals(s.status())).count();
        long reopened = snags.stream().filter(s -> "REJECTED".equals(s.status())).count();
        long overdue = outstanding.stream().filter(s -> s.dueDate() != null && s.dueDate().isBefore(today)).count();
        long critical = outstanding.stream().filter(s -> "CRITICAL".equals(s.severity()) || "HIGH".equals(s.severity())).count();
        int pctDone = snags.isEmpty() ? 100 : (int) Math.round(resolved.size() * 100.0 / snags.size());

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Quality and handover", "Snag List", projectLine(p),
                List.of(new Chip("As at " + DocumentFormat.shortDate(today), Tone.NEUTRAL),
                        outstanding.isEmpty() ? new Chip("All items closed", Tone.OK)
                        : new Chip(outstanding.size() + " outstanding", overdue > 0 ? Tone.BAD : Tone.WARN))));
        b.append(facts(List.of(new Fact("Client", p.clientName()), new Fact("Site", p.siteAddress()),
                new Fact("Contract", p.contractRef()), new Fact("Project manager", p.managerName()))));

        b.append(tiles(List.of(
                new Tile("Items", String.valueOf(snags.size()), "On this list", Tone.INFO),
                new Tile("Outstanding", String.valueOf(outstanding.size()), inProgress + " in progress · " + reopened + " reopened",
                        outstanding.isEmpty() ? Tone.OK : Tone.WARN),
                new Tile("High or critical", String.valueOf(critical), "Still outstanding", critical > 0 ? Tone.BAD : Tone.OK),
                new Tile("Overdue", String.valueOf(overdue), "Past the agreed date", overdue > 0 ? Tone.BAD : Tone.OK),
                new Tile("Resolved", pctDone + "%", resolved.size() + " of " + snags.size() + " items", Tone.OK))));

        b.append(section("01", "Outstanding items", "Grouped by location · tick when verified on the walk-through"));
        if (outstanding.isEmpty()) b.append("<div class=\"none\">No outstanding items.</div>");
        else {
            b.append("<table class=\"grid\"><thead><tr><th class=\"c\" style=\"width:4%\">Ok</th><th style=\"width:8%\">No.</th>"
                    + "<th style=\"width:37%\">Defect</th><th style=\"width:10%\">Severity</th><th style=\"width:15%\">Responsible</th>"
                    + "<th style=\"width:10%\">Due</th><th style=\"width:11%\">Status</th><th class=\"c\" style=\"width:5%\">Photos</th></tr></thead><tbody>");
            for (Map.Entry<String, List<Snag>> g : byLocation(outstanding).entrySet()) {
                b.append("<tr class=\"grp\"><td colspan=\"8\">").append(esc(g.getKey())).append(" · ").append(g.getValue().size())
                        .append(g.getValue().size() == 1 ? " item" : " items").append("</td></tr>");
                for (Snag s : g.getValue()) {
                    boolean late = s.dueDate() != null && s.dueDate().isBefore(today);
                    b.append("<tr><td class=\"c\">").append(tickBox()).append("</td><td class=\"b nowrap\">").append(esc(s.number())).append("</td>");
                    b.append("<td><div class=\"d\">").append(esc(s.title())).append("</div>");
                    if (!blank(s.description())) b.append("<div class=\"s\">").append(esc(s.description())).append("</div>");
                    b.append("</td><td>").append(chip(titleCase(s.severity()), severityTone(s.severity()), false)).append("</td>");
                    b.append("<td>").append(esc(orDash(s.assignedTo()))).append("</td>");
                    b.append("<td class=\"nowrap").append(late ? " late" : "").append("\">")
                            .append(s.dueDate() == null ? "—" : esc(DocumentFormat.shortDate(s.dueDate()))).append("</td>");
                    b.append("<td>").append(chip(snagStatusLabel(s.status()), snagStatusTone(s.status()), false)).append("</td>");
                    b.append("<td class=\"c\">").append(s.photoCount() == 0 ? "—" : String.valueOf(s.photoCount())).append("</td></tr>");
                }
            }
            b.append("</tbody></table>");
        }

        if (!resolved.isEmpty()) {
            b.append(section("02", "Resolved items", String.valueOf(resolved.size())));
            b.append("<table class=\"grid\"><thead><tr><th style=\"width:9%\">No.</th><th style=\"width:46%\">Defect</th>"
                    + "<th style=\"width:25%\">Location</th><th style=\"width:20%\">Resolved</th></tr></thead><tbody>");
            for (Snag s : resolved) {
                b.append("<tr><td class=\"b nowrap\">").append(esc(s.number())).append("</td><td>").append(esc(s.title()))
                        .append("</td><td>").append(esc(orDash(s.location()))).append("</td><td class=\"nowrap\">")
                        .append(s.resolvedAt() == null ? "—" : esc(DocumentFormat.shortDate(s.resolvedAt().atZone(SAST).toLocalDate())))
                        .append("</td></tr>");
            }
            b.append("</tbody></table>");
        }

        b.append(signatures("Joint inspection", "Inspected jointly on the date below. Outstanding items are to be put right by the dates shown; "
                        + "items ticked above were verified as complete during this inspection.",
                List.of(new Signatory("For the contractor", p.managerName(), null, null),
                        new Signatory("For the client / principal agent", null, null, null))));

        String fp = fingerprint("SNAG", p.number(), snags.size(), snags.stream()
                .map(s -> s.number() + s.status() + s.dueDate()).collect(Collectors.joining()));
        String ref = p.number() + " Snag list";
        return page("Snag list " + p.number(), brand, false, ref + " · " + p.name(),
                footer(co.footerLine(), ref, issued(now), fp), null, b.toString());
    }

    static boolean outstanding(Snag s) {
        return "OPEN".equals(s.status()) || "IN_PROGRESS".equals(s.status()) || "REJECTED".equals(s.status());
    }

    /** Locations in alphabetical order (blank last); within a location, most severe first, then by number. */
    static LinkedHashMap<String, List<Snag>> byLocation(List<Snag> items) {
        Comparator<Snag> bySeverity = Comparator.comparingInt(s -> {
            int i = SEVERITY_ORDER.indexOf(s.severity());
            return i < 0 ? 99 : i;
        });
        Map<String, List<Snag>> grouped = items.stream().collect(Collectors.groupingBy(
                s -> blank(s.location()) ? "" : s.location().trim(), TreeMap::new, Collectors.toList()));
        LinkedHashMap<String, List<Snag>> out = new LinkedHashMap<>();
        grouped.forEach((k, v) -> { if (!k.isEmpty()) out.put(k, sorted(v, bySeverity)); });
        if (grouped.containsKey("")) out.put("Location not recorded", sorted(grouped.get(""), bySeverity));
        return out;
    }

    private static List<Snag> sorted(List<Snag> v, Comparator<Snag> bySeverity) {
        return v.stream().sorted(bySeverity.thenComparing(Snag::number)).toList();
    }

    static String snagStatusLabel(String s) {
        return switch (s == null ? "" : s) {
            case "OPEN" -> "Open";
            case "IN_PROGRESS" -> "In progress";
            case "RESOLVED" -> "Resolved";
            case "REJECTED" -> "Reopened";
            default -> titleCase(s);
        };
    }

    private static Tone snagStatusTone(String s) {
        return switch (s == null ? "" : s) {
            case "OPEN" -> Tone.INFO;
            case "IN_PROGRESS" -> Tone.WARN;
            case "RESOLVED" -> Tone.OK;
            case "REJECTED" -> Tone.BAD;
            default -> Tone.NEUTRAL;
        };
    }

    private static Tone severityTone(String s) {
        return switch (s == null ? "" : s) {
            case "CRITICAL", "HIGH" -> Tone.BAD;
            case "MEDIUM" -> Tone.WARN;
            default -> Tone.NEUTRAL;
        };
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Variation order (change order)
    // ═════════════════════════════════════════════════════════════════════════

    public static String changeOrder(DocumentBranding brand, Company co, ProjectInfo p, ChangeOrder c, ZonedDateTime now) {
        String status = c.status() == null ? "DRAFT" : c.status();
        List<Chip> chips = new ArrayList<>();
        chips.add(new Chip(coStatusLabel(status), coStatusTone(status)));
        Chip client = clientChip(c);
        if (client != null) chips.add(client);

        BigDecimal impact = c.costImpact() == null ? BigDecimal.ZERO : c.costImpact();
        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Contract change", "Variation Order", c.number() + " · Revision " + c.revision(), chips));
        b.append(facts(List.of(new Fact("Project", p.number()), new Fact("Contract", p.contractRef()),
                new Fact("Raised", c.createdAt() == null ? null : DocumentFormat.shortDate(c.createdAt().atZone(SAST).toLocalDate())),
                new Fact("Price (excl. VAT)", signedMoney(impact)),
                new Fact("Time impact", daysText(c.scheduleImpactDays())))));

        b.append("<table style=\"margin-top:10pt\"><tr><td style=\"width:49%\" class=\"panel\"><div class=\"lbl\">Contractor</div>")
                .append("<div class=\"b\" style=\"font-size:9.6pt\">").append(esc(co.name())).append("</div>");
        for (String l : co.lines()) b.append("<div class=\"small\">").append(esc(l)).append("</div>");
        b.append("</td><td style=\"width:2%\"></td><td style=\"width:49%\" class=\"panel\"><div class=\"lbl\">Client</div>")
                .append("<div class=\"b\" style=\"font-size:9.6pt\">").append(esc(orDash(p.clientName()))).append("</div>")
                .append("<div class=\"small\">").append(esc(p.name())).append("</div>");
        if (!blank(p.siteAddress())) b.append("<div class=\"small\">").append(esc(p.siteAddress())).append("</div>");
        b.append("</td></tr></table>");

        b.append(section("01", "Description of the change", null));
        b.append("<div class=\"b\" style=\"font-size:10pt;margin:2pt 0 3pt\">").append(esc(c.title())).append("</div>");
        b.append(proseOr(c.description(), "No further description given."));
        b.append(section("02", "Reason", null)).append(proseOr(c.reason(), "No reason recorded."));

        b.append(section("03", "Price", "Amounts exclude VAT"));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:62%\">Item</th><th style=\"width:18%\">Category</th>"
                + "<th class=\"n\" style=\"width:20%\">Amount</th></tr></thead><tbody>");
        if (c.costLines().isEmpty()) {
            b.append("<tr><td class=\"d\">").append(esc(c.title())).append("</td><td>—</td><td class=\"n\">")
                    .append(esc(signedMoney(impact))).append("</td></tr>");
        } else {
            for (CostLine l : c.costLines()) {
                b.append("<tr><td class=\"d\">").append(esc(orDash(l.description()))).append("</td><td>")
                        .append(esc(blank(l.category()) ? "—" : titleCase(l.category()))).append("</td><td class=\"n\">")
                        .append(esc(DocumentFormat.money(l.amount()))).append("</td></tr>");
            }
        }
        b.append("<tr class=\"total\"><td colspan=\"2\">").append(impact.signum() < 0 ? "Net credit to the client" : "Net price of this change")
                .append("</td><td class=\"n\">").append(esc(signedMoney(impact))).append("</td></tr></tbody></table>");

        b.append(section("04", "Time impact", null));
        b.append("<table class=\"keep\"><tr><td style=\"width:38%\" class=\"panel\"><div class=\"lbl\">")
                .append(c.scheduleImpactDays() < 0 ? "Time recovered" : "Extension of time").append("</div>")
                .append("<div class=\"b\" style=\"font-size:15pt\">").append(esc(daysText(c.scheduleImpactDays()))).append("</div>")
                .append("<div class=\"small\">Planned completion now ").append(esc(p.endDate() == null ? "not set" : DocumentFormat.date(p.endDate())))
                .append("</div></td><td style=\"padding-left:12pt\">");
        if (c.taskDelays().isEmpty()) b.append("<div class=\"none\">No individual activities are moved by this change.</div>");
        else {
            b.append("<table class=\"grid\" style=\"margin-top:0\"><thead><tr><th style=\"width:18%\">Activity</th><th>Description</th>"
                    + "<th class=\"n\" style=\"width:20%\">Delay</th></tr></thead><tbody>");
            for (TaskDelay t : c.taskDelays()) {
                b.append("<tr><td class=\"b\">").append(esc(orDash(t.taskNumber()))).append("</td><td>").append(esc(t.taskTitle()))
                        .append("</td><td class=\"n\">").append(esc(daysText(t.delayDays()))).append("</td></tr>");
            }
            b.append("</tbody></table>");
        }
        b.append("</td></tr></table>");

        int n = 5;
        if (!blank(c.scopeImpact()) || !blank(c.riskImpact()) || !blank(c.procurementImpact())) {
            b.append(section("0" + n++, "Other effects", null));
            List<Fact> other = new ArrayList<>();
            if (!blank(c.scopeImpact())) other.add(new Fact("Scope", c.scopeImpact()));
            if (!blank(c.riskImpact())) other.add(new Fact("Risk", c.riskImpact()));
            if (!blank(c.procurementImpact())) other.add(new Fact("Procurement", c.procurementImpact()));
            b.append(fieldGrid(other, other.size()));
        }

        b.append(section("0" + n, "Approval record", null));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:24%\">Step</th><th style=\"width:26%\">By</th>"
                + "<th style=\"width:18%\">When</th><th>Note</th></tr></thead><tbody>");
        record(b, "Raised", c.raisedByName(), c.createdAt(), null);
        if (c.submittedAt() != null) record(b, "Submitted for approval", c.raisedByName(), c.submittedAt(), "Revision " + c.revision());
        if (c.approvedAt() != null) record(b, "Approved by the contractor", c.approvedByName(), c.approvedAt(),
                c.baselineVersion() == null ? null : "Budget and programme updated (baseline v" + c.baselineVersion() + ")");
        if (c.rejectedAt() != null) record(b, "Rejected", null, c.rejectedAt(), c.rejectionReason());
        if (c.withdrawnAt() != null) record(b, "Withdrawn", c.raisedByName(), c.withdrawnAt(), c.withdrawnReason());
        if (c.clientApprovedAt() != null) record(b, "Accepted by the client", p.clientName(), c.clientApprovedAt(), null);
        if (c.clientDisputedAt() != null) record(b, "Disputed by the client", p.clientName(), c.clientDisputedAt(), c.clientDisputeReason());
        if (c.clientDisputeResolvedAt() != null) record(b, "Dispute resolved", null, c.clientDisputeResolvedAt(), c.clientDisputeResolution());
        b.append("</tbody></table>");

        b.append(signatures("Agreement", "The parties agree to the change described above and to its effect on cost and time. "
                        + "All other terms of the contract remain unchanged.",
                List.of(new Signatory("Prepared by", c.raisedByName(), dateOf(c.submittedAt()), null),
                        new Signatory("Approved for the contractor", c.approvedByName(), dateOf(c.approvedAt()),
                                c.approvedAt() == null ? null : "Approved electronically " + stamp(c.approvedAt())),
                        new Signatory("Accepted for the client", p.clientName(), dateOf(c.clientApprovedAt()),
                                c.clientApprovedAt() == null ? null : "Accepted online " + stamp(c.clientApprovedAt())))));

        String watermark = switch (status) {
            case "DRAFT" -> "DRAFT";
            case "REJECTED" -> "REJECTED";
            case "WITHDRAWN" -> "WITHDRAWN";
            default -> null;
        };
        String fp = fingerprint("CO", p.number(), c.number(), c.revision(), status, impact.toPlainString(), c.scheduleImpactDays(),
                c.title(), c.description(), c.approvedAt(), c.clientApprovedAt());
        String ref = p.number() + " " + c.number() + " rev " + c.revision();
        return page("Variation order " + c.number(), brand, false, ref + " · " + p.name(),
                footer(co.footerLine(), ref, issued(now), fp), watermark, b.toString());
    }

    private static void record(StringBuilder b, String step, String by, Instant when, String note) {
        b.append("<tr><td class=\"d\">").append(esc(step)).append("</td><td>").append(esc(orDash(by))).append("</td><td class=\"nowrap\">")
                .append(esc(when == null ? "—" : stamp(when))).append("</td><td>").append(esc(note == null ? "" : note)).append("</td></tr>");
    }

    static String coStatusLabel(String s) {
        return switch (s) {
            case "DRAFT" -> "Draft";
            case "SUBMITTED" -> "Awaiting approval";
            case "APPROVED" -> "Approved";
            case "REJECTED" -> "Rejected";
            case "WITHDRAWN" -> "Withdrawn";
            default -> titleCase(s);
        };
    }

    private static Tone coStatusTone(String s) {
        return switch (s) {
            case "APPROVED" -> Tone.OK;
            case "SUBMITTED" -> Tone.INFO;
            case "REJECTED" -> Tone.BAD;
            default -> Tone.NEUTRAL;
        };
    }

    /** The client's position, shown only once the contractor has approved (before that there is nothing to accept). */
    static Chip clientChip(ChangeOrder c) {
        if (c.clientDisputedAt() != null && c.clientDisputeResolvedAt() == null) return new Chip("Client disputes", Tone.BAD);
        if (c.clientApprovedAt() != null) return new Chip("Client accepted", Tone.OK);
        if (c.clientDisputeResolvedAt() != null) return new Chip("Dispute resolved", Tone.INFO);
        if ("APPROVED".equals(c.status())) return new Chip("Awaiting client", Tone.WARN);
        return null;
    }

    static String signedMoney(BigDecimal v) {
        BigDecimal x = v == null ? BigDecimal.ZERO : v;
        return x.signum() > 0 ? "+" + DocumentFormat.money(x) : DocumentFormat.money(x);
    }

    static String daysText(int days) {
        if (days == 0) return "None";
        int a = Math.abs(days);
        return (days > 0 ? "+" : "−") + a + (a == 1 ? " day" : " days");
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Portfolio report
    // ═════════════════════════════════════════════════════════════════════════

    public static String portfolio(DocumentBranding brand, Company co, ReportResponse r, ZonedDateTime now) {
        var d = r.delivery();
        var m = r.money();
        String period = DocumentFormat.shortDate(r.from()) + " – " + DocumentFormat.shortDate(r.to());

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, co));
        b.append(titleBlock("Portfolio report", "Projects Portfolio", period, List.of()));
        b.append(facts(List.of(new Fact("Period", period), new Fact("Projects", String.valueOf(r.projects().size())),
                new Fact("Completed in period", String.valueOf(d.completed())),
                new Fact("Live and past end date", String.valueOf(d.liveOverdue())),
                new Fact("Over budget", m.overBudgetProjects() + " · " + DocumentFormat.money(m.costOverrun())))));

        Integer avg = d.avgFinishVarianceDays();
        b.append(tiles(List.of(
                new Tile("Completed", String.valueOf(d.completed()), "In the period", Tone.INFO),
                new Tile("On time", d.onTimePct() == null ? "—" : d.onTimePct() + "%", d.onTime() + " of " + d.completed() + " completed",
                        d.onTimePct() == null ? Tone.NEUTRAL : d.onTimePct() >= 80 ? Tone.OK : d.onTimePct() >= 60 ? Tone.WARN : Tone.BAD),
                new Tile("Finish vs baseline", avg == null ? "—" : signedDays(avg), "Average, completed projects",
                        avg == null ? Tone.NEUTRAL : avg <= 0 ? Tone.OK : avg <= 7 ? Tone.WARN : Tone.BAD),
                new Tile("Revenue", compactMoney(m.revenue()), "Completed projects", Tone.INFO),
                new Tile("Margin", compactMoney(m.margin()), m.marginPct() == null ? "Completed projects" : m.marginPct() + "% of revenue",
                        marginTone(m.margin())),
                new Tile("Forecast margin", compactMoney(m.liveForecastMargin()),
                        m.liveForecastMarginPct() == null ? "Live projects" : m.liveForecastMarginPct() + "% · live projects",
                        marginTone(m.liveForecastMargin())))));
        if (d.liveForecastLate() > 0 || r.hiddenCostProjects() > 0) {
            b.append("<div class=\"foot-note\">").append(d.liveForecastLate()).append(" live project(s) forecast to finish after baseline.");
            if (r.hiddenCostProjects() > 0) b.append(" Costs of ").append(r.hiddenCostProjects())
                    .append(" project(s) you may not see are left out of the money figures.");
            b.append("</div>");
        }

        b.append(section("01", "Projects", r.projects().size() + " projects"));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:24%\">Project</th><th style=\"width:8%\">Status</th>"
                + "<th style=\"width:6%\">Health</th><th style=\"width:8%\">End</th><th style=\"width:8%\">Completed</th>"
                + "<th style=\"width:7%\">On time</th><th class=\"n\" style=\"width:10%\">Contract</th><th class=\"n\" style=\"width:10%\">Actual cost</th>"
                + "<th class=\"n\" style=\"width:10%\">Forecast</th><th class=\"n\" style=\"width:9%\">Margin</th></tr></thead><tbody>");
        if (r.projects().isEmpty()) b.append("<tr><td colspan=\"10\" class=\"none\">No projects in this period.</td></tr>");
        int i = 0;
        for (ReportResponse.ProjectRow p : r.projects()) {
            b.append("<tr").append(i++ % 2 == 1 ? " class=\"zebra\"" : "").append("><td><div class=\"d\">").append(esc(p.projectNumber()))
                    .append(" · ").append(esc(p.name())).append("</div><div class=\"s\">").append(esc(orDash(p.clientName())));
            if (!blank(p.projectType())) b.append(" · ").append(esc(titleCase(p.projectType())));
            b.append("</div></td>");
            b.append("<td>").append(chip(titleCase(p.status()), projectStatusTone(p.status()), false)).append("</td>");
            b.append("<td>").append(chip(titleCase(p.health()), healthTone(p.health()), false)).append("</td>");
            boolean pastEnd = p.endDate() != null && p.completedOn() == null && p.endDate().isBefore(now.toLocalDate())
                    && ("ACTIVE".equals(p.status()) || "ON_HOLD".equals(p.status()));
            b.append("<td class=\"nowrap").append(pastEnd ? " late" : "").append("\">")
                    .append(esc(p.endDate() == null ? "—" : DocumentFormat.shortDate(p.endDate()))).append("</td>");
            b.append("<td class=\"nowrap\">").append(esc(p.completedOn() == null ? "—" : DocumentFormat.shortDate(p.completedOn()))).append("</td>");
            b.append("<td class=\"nowrap").append(Boolean.FALSE.equals(p.onTime()) ? " late" : "").append("\">")
                    .append(p.onTime() == null ? "—" : p.onTime() ? "Yes" : "No, " + esc(signedDays(p.finishVarianceDays()))).append("</td>");
            if (!p.costVisible()) {
                b.append("<td colspan=\"4\" class=\"r muted\">Cost not visible to you</td>");
            } else {
                b.append("<td class=\"n\">").append(esc(moneyOrDash(p.contractValue()))).append("</td>");
                b.append("<td class=\"n\">").append(esc(moneyOrDash(p.actual()))).append("</td>");
                b.append("<td class=\"n\">").append(esc(moneyOrDash(p.forecast()))).append("</td>");
                b.append("<td class=\"n").append(p.margin() != null && p.margin().signum() < 0 ? " late" : " b").append("\">")
                        .append(esc(moneyOrDash(p.margin())));
                if (p.margin() != null) b.append("<div class=\"s\">").append(p.marginPct() == null ? "" : p.marginPct() + "% · ")
                        .append(p.forecastMargin() ? "forecast" : "actual").append("</div>");
                b.append("</td>");
            }
            b.append("</tr>");
        }
        b.append("</tbody></table>");
        b.append("<div class=\"foot-note\">Margin is contract value less actual cost for completed projects, and contract value less "
                + "forecast at completion for live ones. Amounts exclude VAT.</div>");

        b.append(groups("02", "By client", r.byClient()));
        b.append(groups("03", "By project type", r.byType()));

        String fp = fingerprint("PORTFOLIO", r.from(), r.to(), r.projects().size(), m.revenue(), m.margin(), m.liveForecastMargin());
        String ref = "Portfolio report " + r.from() + " to " + r.to();
        return page(ref, brand, true, ref, footer(co.footerLine(), ref, issued(now), fp), null, b.toString());
    }

    private static String groups(String no, String title, List<ReportResponse.GroupRow> rows) {
        StringBuilder b = new StringBuilder(section(no, title, null));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:30%\"></th><th class=\"n\">Projects</th><th class=\"n\">Completed</th>"
                + "<th class=\"n\">On time</th><th class=\"n\">Revenue</th><th class=\"n\">Cost</th><th class=\"n\">Margin</th></tr></thead><tbody>");
        if (rows.isEmpty()) b.append("<tr><td colspan=\"7\" class=\"none\">No projects.</td></tr>");
        for (ReportResponse.GroupRow g : rows) {
            b.append("<tr><td class=\"d\">").append(esc(blank(g.key()) ? "Not set" : titleCaseIfUpper(g.key()))).append("</td><td class=\"n\">")
                    .append(g.projects()).append("</td><td class=\"n\">").append(g.completed()).append("</td><td class=\"n\">")
                    .append(g.completed() == 0 ? "—" : g.onTime() + " of " + g.completed()).append("</td><td class=\"n\">")
                    .append(esc(DocumentFormat.money(g.revenue()))).append("</td><td class=\"n\">").append(esc(DocumentFormat.money(g.cost())))
                    .append("</td><td class=\"n").append(g.margin() != null && g.margin().signum() < 0 ? " late" : " b").append("\">")
                    .append(esc(DocumentFormat.money(g.margin()))).append(g.marginPct() == null ? "" : " (" + g.marginPct() + "%)")
                    .append("</td></tr>");
        }
        b.append("</tbody></table>");
        return b.toString();
    }

    private static Tone marginTone(BigDecimal v) {
        return v == null ? Tone.NEUTRAL : v.signum() < 0 ? Tone.BAD : Tone.OK;
    }

    private static Tone healthTone(String h) {
        return switch (h == null ? "" : h) {
            case "GREEN" -> Tone.OK;
            case "AMBER" -> Tone.WARN;
            case "RED" -> Tone.BAD;
            default -> Tone.NEUTRAL;
        };
    }

    private static Tone projectStatusTone(String s) {
        return switch (s == null ? "" : s) {
            case "ACTIVE" -> Tone.INFO;
            case "COMPLETED", "CLOSED" -> Tone.OK;
            case "ON_HOLD" -> Tone.WARN;
            case "CANCELLED" -> Tone.BAD;
            default -> Tone.NEUTRAL;
        };
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Shared helpers
    // ═════════════════════════════════════════════════════════════════════════

    private static String projectLine(ProjectInfo p) {
        return p.number() + " · " + p.name();
    }

    static String issued(ZonedDateTime now) {
        return now.withZoneSameInstant(SAST).format(STAMP) + " SAST";
    }

    static String stamp(Instant i) {
        return i == null ? "—" : i.atZone(SAST).format(STAMP);
    }

    private static String dateOf(Instant i) {
        return i == null ? null : DocumentFormat.shortDate(i.atZone(SAST).toLocalDate());
    }

    /** For headline tiles: R 31.25 m, R 612 k, R 950. Tables keep the full amount. */
    static String compactMoney(BigDecimal v) {
        if (v == null) return "—";
        BigDecimal a = v.abs();
        String sign = v.signum() < 0 ? "−" : "";
        if (a.compareTo(BigDecimal.valueOf(1_000_000)) >= 0)
            return sign + "R " + DocumentFormat.number(a.divide(BigDecimal.valueOf(1_000_000)), 2) + " m";
        if (a.compareTo(BigDecimal.valueOf(10_000)) >= 0)
            return sign + "R " + DocumentFormat.number(a.divide(BigDecimal.valueOf(1_000)), 0) + " k";
        return sign + "R " + DocumentFormat.number(a, 0);
    }

    private static String moneyOrDash(BigDecimal v) { return v == null ? "—" : DocumentFormat.money(v); }

    static String signedDays(Integer n) {
        if (n == null) return "";
        return (n > 0 ? "+" : n < 0 ? "−" : "") + Math.abs(n) + (Math.abs(n) == 1 ? " day" : " days");
    }

    /** IN_PROGRESS → In progress; leaves mixed-case text as written. */
    static String titleCase(String s) {
        if (blank(s)) return "";
        String t = s.trim().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String titleCaseIfUpper(String s) {
        return s.equals(s.toUpperCase(Locale.ROOT)) && s.chars().anyMatch(Character::isLetter) ? titleCase(s) : s;
    }
}
