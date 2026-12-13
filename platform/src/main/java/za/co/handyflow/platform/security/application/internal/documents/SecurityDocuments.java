package za.co.handyflow.platform.security.application.internal.documents;

import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.*;
import za.co.handyflow.platform.security.dto.GuardAttendanceReport;
import za.co.handyflow.platform.security.dto.IncidentCaseDtos.EventItem;
import za.co.handyflow.platform.security.dto.IncidentResponse;
import za.co.handyflow.platform.security.dto.MonthlySummaryReport;
import za.co.handyflow.platform.security.dto.SiteAccessReport;
import za.co.handyflow.platform.security.dto.SiteCoverageReport;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static za.co.handyflow.platform.security.application.internal.documents.SecDocFormat.*;
import static za.co.handyflow.platform.security.application.internal.documents.SecDocKit.*;

/**
 * The ten Security documents, as complete HTML pages for the shared OpenHTMLtoPDF renderer. Pure functions of their
 * inputs: no Spring, no repositories, no clock (the issue time and today come in {@link Ctx}).
 */
public final class SecurityDocuments {

    private SecurityDocuments() {}

    static final String CONFIDENTIAL = "CONFIDENTIAL";

    // \u2550\u2550 1. Incident report \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String incident(Ctx ctx, IncidentResponse i, String assignee, List<EventItem> events, List<String> evidence) {
        String ref = "INC-" + shortId(i.id());
        String sev = i.severity() == null ? "" : i.severity().toUpperCase(Locale.ROOT);
        boolean serious = sev.equals("CRITICAL") || sev.equals("HIGH");
        boolean resolved = isClosed(i.status());
        List<EventItem> ev = events == null ? List.of() : events;
        List<String> files = evidence == null ? List.of() : evidence;

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Incident report", orDash(i.title()), "Reference " + ref,
                List.of(new Chip(human(sev) + " severity", severityTone(sev)), new Chip(human(i.status()), statusTone(i.status())))));
        b.append(facts(List.of(
                new Fact("Site", i.siteName()),
                new Fact("Reported", dateTime(i.reportedAt(), ctx.zone())),
                new Fact("Incident type", human(i.type() == null ? "GENERAL" : i.type())),
                new Fact("Reported by", i.guardName()))));

        String ack = between(i.reportedAt(), i.acknowledgedAt());
        String res = resolved ? between(i.reportedAt(), i.resolvedAt()) : "";
        String openFor = resolved ? "" : between(i.reportedAt(), ctx.issuedAt());
        b.append(tiles(List.of(
                new Tile("Time to acknowledge", blank(ack) ? "Not yet" : ack, i.acknowledgedAt() == null ? "awaiting control room" : "from report",
                        i.acknowledgedAt() == null ? "bad" : "accent"),
                resolved ? new Tile("Time to resolve", orDash(res), "from report", "ok")
                         : new Tile("Open for", orDash(openFor), "at time of issue", "warn"),
                new Tile("Actions logged", count(ev.size()), "on the timeline", "neutral"),
                new Tile("Evidence files", count(files.size()), "held in the evidence store", "info"))));

        b.append(section(1, "Incident details"));
        b.append(kv(List.of(
                new Fact("Incident type", human(i.type() == null ? "GENERAL" : i.type())),
                new Fact("Severity", human(sev)),
                new Fact("Status", human(i.status())),
                new Fact("Assigned to", blank(assignee) ? "Not assigned" : assignee),
                new Fact("Site", i.siteName()),
                new Fact("Guard on duty", i.guardName()),
                new Fact("Reported", dateTime(i.reportedAt(), ctx.zone())),
                new Fact("Acknowledged", i.acknowledgedAt() == null ? "Not yet acknowledged" : dateTime(i.acknowledgedAt(), ctx.zone())),
                new Fact("Resolved", i.resolvedAt() == null ? "Not yet resolved" : dateTime(i.resolvedAt(), ctx.zone())),
                new Fact("Last updated", dateTime(i.updatedAt(), ctx.zone())),
                new Fact("GPS position", blank(coords(i.latitude(), i.longitude())) ? "Not captured" : coords(i.latitude(), i.longitude())),
                new Fact("Shift reference", i.shiftId() == null ? "" : "SH-" + shortId(i.shiftId())))));

        b.append(section(2, "What happened"));
        b.append("<div class=\"narr\">").append(blank(i.description()) ? "<p class=\"muted\">No description was recorded.</p>"
                : prose(i.description())).append("</div>");

        b.append(section(3, "Actions and timeline"));
        List<Step> steps = new ArrayList<>();
        if (ev.isEmpty()) {
            steps.add(new Step(dateTime(i.reportedAt(), ctx.zone()), "Incident reported", i.guardName(), null, severityTone(sev)));
            if (i.acknowledgedAt() != null) steps.add(new Step(dateTime(i.acknowledgedAt(), ctx.zone()), "Acknowledged", null, null, "info"));
            if (i.resolvedAt() != null) steps.add(new Step(dateTime(i.resolvedAt(), ctx.zone()), "Resolved", null, null, "ok"));
        } else {
            for (EventItem e : ev) {
                String what = human(e.eventType());
                if (!blank(e.toStatus()) && !what.toLowerCase(Locale.ROOT).contains(e.toStatus().toLowerCase(Locale.ROOT).replace('_', ' ')))
                    what += " \u2192 " + human(e.toStatus());
                steps.add(new Step(dateTime(e.at(), ctx.zone()), what, e.byName(), e.note(), eventTone(e.eventType())));
            }
        }
        b.append(timeline(steps));

        b.append(section(4, "Evidence register"));
        if (files.isEmpty()) {
            b.append(muted("No evidence files are on record for this incident."));
        } else {
            List<List<String>> rows = new ArrayList<>();
            for (int n = 0; n < files.size(); n++) rows.add(List.of(t(String.valueOf(n + 1)), t(files.get(n)), t("Evidence store")));
            b.append(table(List.of("#", "File", "Held in"), new int[]{6, 70, 24}, new boolean[]{false, false, false}, rows, null));
            b.append("<p class=\"small\">Originals are kept unchanged in the evidence store. Ask the company for certified copies.</p>");
        }

        b.append(section(5, "Sign-off"));
        b.append(signOff(List.of("Reporting officer", "Supervisor or control room", "Client representative")));
        b.append(callout("info", "About this report",
                "This is the incident record as it stood when the report was issued. If any detail changes, the document "
                        + "fingerprint in the footer changes too. Where a crime was committed, report it to SAPS and quote the SAPS case number in follow-ups."));

        return page(new Page("Incident report " + ref, false, CONFIDENTIAL, serious ? "critical" : "ink",
                "Incident report " + ref, ref, issued(ctx.issuedAt(), ctx.zone()), null, null), ctx.brand(), b.toString());
    }

    static String severityTone(String sev) {
        return switch (sev == null ? "" : sev.toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> "critical";
            case "HIGH" -> "bad";
            case "MEDIUM" -> "warn";
            case "LOW" -> "info";
            default -> "neutral";
        };
    }

    static String statusTone(String status) {
        if (isClosed(status)) return "ok";
        String s = status == null ? "" : status.toUpperCase(Locale.ROOT);
        if (s.equals("OPEN") || s.equals("NEW") || s.equals("ESCALATED")) return "bad";
        return "warn";
    }

    static boolean isClosed(String status) {
        String s = status == null ? "" : status.toUpperCase(Locale.ROOT);
        return s.equals("RESOLVED") || s.equals("CLOSED");
    }

    static String eventTone(String type) {
        String s = type == null ? "" : type.toUpperCase(Locale.ROOT);
        if (s.contains("ESCALAT")) return "bad";
        if (s.contains("RESOLV") || s.contains("CLOS")) return "ok";
        if (s.contains("REOPEN")) return "warn";
        if (s.contains("ACK")) return "info";
        return "accent";
    }

    // \u2550\u2550 2. Firearm register and chain of custody \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String firearm(Ctx ctx, Firearm f, List<Custody> rows) {
        String status = f.status() == null ? "" : f.status().toUpperCase(Locale.ROOT);
        boolean lost = status.equals("LOST");
        long daysToExpiry = f.licenceExpiry() == null ? Long.MIN_VALUE : ChronoUnit.DAYS.between(ctx.today(), f.licenceExpiry());
        Chip licence = f.licenceExpiry() == null ? new Chip("Licence expiry unknown", "warn")
                : (f.licenceExpired() || daysToExpiry < 0) ? new Chip("Licence expired", "bad")
                : daysToExpiry <= 90 ? new Chip("Licence renews soon", "warn") : new Chip("Licence valid", "ok");

        long issues = rows.stream().filter(r -> "ISSUE".equalsIgnoreCase(r.action())).count();
        long returns = rows.stream().filter(r -> "RETURN".equalsIgnoreCase(r.action())).count();
        long shorts = rows.stream().filter(r -> !blank(r.shortReason())).count();
        String title = f.serial() + (blank(f.makeModel()) ? "" : " \u00b7 " + f.makeModel());

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Firearm register and chain of custody", title, "SAPS licence " + orDash(f.licenceNumber()),
                List.of(new Chip(human(status), firearmTone(status)), licence)));
        b.append(facts(List.of(
                new Fact("Serial number", f.serial()),
                new Fact("Type", human(f.type())),
                new Fact("Licence expiry", date(f.licenceExpiry())),
                new Fact("Currently with", blank(f.assignedTo()) ? "In the armoury" : f.assignedTo()))));

        if (lost) {
            String due = f.sapsReportDueAt() == null ? "" : " The SAPS report was due by " + dateTime(f.sapsReportDueAt(), ctx.zone()) + ".";
            String caseNo = blank(f.sapsCaseNumber()) ? "No SAPS case number has been recorded yet." : "SAPS case number " + f.sapsCaseNumber() + ".";
            b.append(callout("bad", f.sapsReportOverdue() ? "Reported lost \u00b7 SAPS report overdue" : "Reported lost",
                    "Reported lost on " + orDash(dateTime(f.lostReportedAt(), ctx.zone())) + ". " + caseNo + due));
        }

        b.append(tiles(List.of(
                new Tile("Issues", count(issues), "on this record", "info"),
                new Tile("Returns", count(returns), issues > returns ? (issues - returns) + " not yet returned" : "all returned", issues > returns ? "warn" : "ok"),
                new Tile("Short ammunition", count(shorts), shorts == 0 ? "every round accounted for" : "returns with rounds missing", shorts == 0 ? "ok" : "bad"),
                new Tile("Licence", daysToExpiry == Long.MIN_VALUE ? "\u2013" : daysToExpiry < 0 ? "Expired" : count(daysToExpiry) + " days",
                        daysToExpiry == Long.MIN_VALUE ? "expiry not recorded" : daysToExpiry < 0 ? "since " + date(f.licenceExpiry()) : "until renewal",
                        licence.tone()))));

        b.append(section(1, "Firearm details"));
        b.append(kv(List.of(
                new Fact("Serial number", f.serial()), new Fact("Type", human(f.type())),
                new Fact("Make and model", f.makeModel()), new Fact("Calibre", f.calibre()),
                new Fact("SAPS licence", f.licenceNumber()), new Fact("Licence issued", date(f.licenceIssued())),
                new Fact("Licence expiry", date(f.licenceExpiry())), new Fact("Status", human(status)),
                new Fact("Currently with", blank(f.assignedTo()) ? "In the armoury" : f.assignedTo()),
                new Fact("Last serviced", f.lastService() == null ? "Not recorded" : date(f.lastService())),
                new Fact("Next service due", date(f.nextServiceDue())),
                new Fact("SAPS case number", lost ? orDash(f.sapsCaseNumber()) : "Not applicable"))));
        if (!blank(f.notes())) b.append(callout("neutral", "Notes", f.notes()));

        b.append(section(2, "Chain of custody"));
        if (rows.isEmpty()) {
            b.append(muted("No issues or returns have been recorded for this firearm."));
        } else {
            List<List<String>> cells = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (Custody c : rows) {
                boolean issue = "ISSUE".equalsIgnoreCase(c.action());
                cells.add(List.of(
                        t(dateTime(c.at(), ctx.zone())),
                        chip(issue ? "Issued" : "Returned", issue ? "info" : "ok"),
                        two(c.guard(), blank(c.guardPsira()) ? null : "PSiRA " + c.guardPsira()),
                        t(c.witness()),
                        two(c.ammo(), blank(c.shortReason()) ? null : "Short: " + c.shortReason()),
                        t(c.condition())));
                tones.add(blank(c.shortReason()) ? null : "bad");
            }
            b.append(table(List.of("Date and time", "Action", "Guard", "Witness", "Ammunition", "Condition"),
                    new int[]{17, 11, 20, 16, 16, 20}, new boolean[]{false, false, false, false, false, false}, cells, tones));
        }

        b.append(section(3, "Certification"));
        b.append("<p class=\"small\">We certify that the entries above are a true copy of the firearm register kept for this firearm.</p>");
        b.append(signOff(List.of("Armourer", "Responsible person", "Inspected by")));

        return page(new Page("Firearm register " + f.serial(), false, CONFIDENTIAL, lost ? "critical" : "ink",
                "Firearm register \u00b7 " + f.serial(), "FA-" + f.serial(), issued(ctx.issuedAt(), ctx.zone()), lost ? "LOST" : null, null),
                ctx.brand(), b.toString());
    }

    static String firearmTone(String status) {
        return switch (status) {
            case "IN_ARMOURY", "AVAILABLE", "STORED" -> "ok";
            case "ISSUED" -> "info";
            case "LOST", "STOLEN" -> "critical";
            case "MAINTENANCE", "IN_SERVICE", "REPAIR" -> "warn";
            default -> "neutral";
        };
    }

    // \u2550\u2550 3. Gross pay statement \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String payStatement(Ctx ctx, PayGuard g, PayPeriod p, List<PayLine> lines) {
        String status = p.status() == null ? "" : p.status().toUpperCase(Locale.ROOT);
        BigDecimal ordinary = sumHours(lines, "REGULAR"), overtime = sumHours(lines, "OVERTIME");
        BigDecimal premium = sumHours(lines, "SUNDAY").add(sumHours(lines, "PUBLIC_HOLIDAY"));
        long gross = lines.stream().mapToLong(PayLine::grossCents).sum();

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Gross pay statement", g.name(), p.name(),
                List.of(new Chip(human(status), payTone(status)))));
        b.append(facts(List.of(
                new Fact("Employer", ctx.company().name()),
                new Fact("Employee code", g.employeeCode()),
                new Fact("Grade", g.grade()),
                new Fact("PSiRA number", g.psiraNumber()),
                new Fact("Pay period", date(p.start()) + " \u2013 " + date(p.end())))));
        b.append(tiles(List.of(
                new Tile("Ordinary hours", hours(ordinary), "normal time", "neutral"),
                new Tile("Overtime hours", hours(overtime), "overtime rate", overtime.signum() > 0 ? "warn" : "neutral"),
                new Tile("Sunday and holiday", hours(premium), "premium hours", premium.signum() > 0 ? "info" : "neutral"),
                new Tile("Gross pay", rand(gross), "before deductions", "accent"))));

        b.append(section(1, "Summary by pay type"));
        Map<String, List<PayLine>> byType = new LinkedHashMap<>();
        List<PayLine> ordered = new ArrayList<>(lines);
        ordered.sort(Comparator.comparingInt(l -> PAY_ORDER.indexOf(l.typeCode()) < 0 ? 99 : PAY_ORDER.indexOf(l.typeCode())));
        for (PayLine l : ordered) byType.computeIfAbsent(l.typeLabel(), k -> new ArrayList<>()).add(l);
        List<List<String>> sum = new ArrayList<>();
        List<String> sumTone = new ArrayList<>();
        BigDecimal allHours = BigDecimal.ZERO;
        for (var e : byType.entrySet()) {
            BigDecimal h = e.getValue().stream().map(PayLine::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
            long amt = e.getValue().stream().mapToLong(PayLine::grossCents).sum();
            long rates = e.getValue().stream().mapToLong(PayLine::rateCents).distinct().count();
            allHours = allHours.add(h);
            sum.add(List.of(t(e.getKey()), t(count(e.getValue().size())), t(hours(h)),
                    t(rates == 1 ? rand(e.getValue().get(0).rateCents()) : "Various"), t(rand(amt))));
            sumTone.add(null);
        }
        sum.add(List.of(t("Total"), t(count(lines.size())), t(hours(allHours)), "", t(rand(gross))));
        sumTone.add("total");
        b.append(table(List.of("Pay type", "Lines", "Hours", "Rate per hour", "Amount"), new int[]{34, 12, 14, 20, 20},
                new boolean[]{false, true, true, true, true}, sum, sumTone));

        b.append(section(2, "Shifts worked"));
        if (lines.isEmpty()) {
            b.append(muted("No payable shifts were recorded for this guard in this period."));
        } else {
            List<List<String>> rows = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (PayLine l : lines) {
                rows.add(List.of(t(dayShort(l.date())), t(l.typeLabel()), t(hours(l.hours())), t(rand(l.rateCents())), t(rand(l.grossCents()))));
                tones.add(null);
            }
            rows.add(List.of(t("Total"), "", t(hours(allHours)), "", t(rand(gross))));
            tones.add("total");
            b.append(table(List.of("Date", "Pay type", "Hours", "Rate per hour", "Amount"), new int[]{22, 30, 14, 17, 17},
                    new boolean[]{false, false, true, true, true}, rows, tones));
        }

        b.append(callout("info", "This is not a payslip",
                "This statement shows gross pay only: hours worked and the rates applied. PAYE, UIF and any other deductions are "
                        + "worked out by the company's payroll system, so the amount paid into your account will be lower. "
                        + "If a line looks wrong, ask your supervisor before the period is paid."));

        return page(new Page("Pay statement " + g.name() + " " + p.name(), false, "PRIVATE AND CONFIDENTIAL", "ink",
                "Gross pay statement \u00b7 " + g.name(), p.name(), issued(ctx.issuedAt(), ctx.zone()),
                status.equals("DRAFT") ? "DRAFT" : null, null), ctx.brand(), b.toString());
    }

    /** The order pay types are summarised in. */
    static final List<String> PAY_ORDER = List.of("REGULAR", "OVERTIME", "SUNDAY", "PUBLIC_HOLIDAY", "ALLOWANCE", "DEDUCTION");

    private static BigDecimal sumHours(List<PayLine> lines, String type) {
        return lines.stream().filter(l -> type.equals(l.typeCode())).map(PayLine::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static String payTone(String status) {
        return switch (status) {
            case "PAID" -> "ok";
            case "APPROVED", "EXPORTED" -> "info";
            case "DRAFT" -> "warn";
            default -> "neutral";
        };
    }

    // \u2550\u2550 4. Site coverage report \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String siteCoverage(Ctx ctx, SiteCoverageReport r) {
        String month = monthName(r.month());
        int open = Math.max(0, r.totalShifts() - r.completedShifts() - r.missedShifts() - r.cancelledShifts() - r.pulledShifts());
        double patrolPct = r.patrolRoundsExpected() == 0 ? Double.NaN : 100.0 * r.patrolRoundsCompleted() / r.patrolRoundsExpected();

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Site coverage report", r.siteName(), month,
                List.of(new Chip("Coverage " + pct(r.shiftCompletionRatePct()), coverageTone(r.shiftCompletionRatePct())))));
        b.append(tiles(List.of(
                new Tile("Shift coverage", pct(r.shiftCompletionRatePct()), r.completedShifts() + " of " + r.totalShifts() + " shifts", coverageTone(r.shiftCompletionRatePct())),
                new Tile("Guard hours", hours(r.totalGuardHours()), "on site", "accent"),
                new Tile("Patrols done", Double.isNaN(patrolPct) ? "\u2013" : pct(patrolPct),
                        r.patrolRoundsCompleted() + " of " + r.patrolRoundsExpected() + " rounds", Double.isNaN(patrolPct) ? "neutral" : coverageTone(patrolPct)),
                new Tile("Checkpoint scans", count(r.checkpointScans()), "proof of patrol", "info"),
                new Tile("Incidents", count(r.totalIncidents()), "reported", r.totalIncidents() == 0 ? "ok" : "warn"))));

        b.append(section(1, "Shift coverage"));
        List<Share> shifts = new ArrayList<>(List.of(new Share("Completed", r.completedShifts(), "ok"),
                new Share("Missed", r.missedShifts(), "bad"), new Share("Pulled early", r.pulledShifts(), "warn"),
                new Share("Cancelled", r.cancelledShifts(), "neutral")));
        if (open > 0) shifts.add(new Share("Open or upcoming", open, "info"));
        b.append(shares(shifts));
        if (r.missedShifts() > 0)
            b.append(callout("bad", "Missed shifts", plural(r.missedShifts(), "shift was", "shifts were") + " not covered this month. "
                    + "The operations team reviews each one with the client."));

        b.append(section(2, "Patrols"));
        b.append(kv(List.of(new Fact("Rounds expected", count(r.patrolRoundsExpected())), new Fact("Rounds completed", count(r.patrolRoundsCompleted())),
                new Fact("Rounds missed", count(r.patrolRoundsMissed())), new Fact("Checkpoint scans", count(r.checkpointScans())))));
        if (!Double.isNaN(patrolPct)) b.append("<div style=\"margin-top:6pt\">").append(bar(patrolPct, coverageTone(patrolPct))).append("</div>");

        b.append(section(3, "Incidents by severity"));
        b.append(severityBlock(r.incidentsBySeverity(), "No incidents were reported at this site in " + month + "."));

        b.append(section(4, "Sign-off"));
        b.append(signOff(List.of("Operations manager", "Client representative")));

        String ref = "COV-" + compactMonth(r.month());
        return page(new Page("Site coverage " + r.siteName() + " " + month, false, null, null,
                "Site coverage \u00b7 " + r.siteName() + " \u00b7 " + month, ref, issued(ctx.issuedAt(), ctx.zone()), null,
                "Figures for " + month + " in company time"), ctx.brand(), b.toString());
    }

    // \u2550\u2550 5. Guard attendance report \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String guardAttendance(Ctx ctx, GuardAttendanceReport r) {
        String month = monthName(r.month());
        int open = Math.max(0, r.totalShifts() - r.completedShifts() - r.missedShifts() - r.cancelledShifts() - r.pulledShifts());

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Guard attendance report", r.guardName(), month,
                List.of(new Chip("Attendance " + pct(r.attendanceRatePct()), coverageTone(r.attendanceRatePct())))));
        b.append(tiles(List.of(
                new Tile("Attendance", pct(r.attendanceRatePct()), r.completedShifts() + " of " + r.totalShifts() + " shifts", coverageTone(r.attendanceRatePct())),
                new Tile("Hours worked", hours(r.totalHoursWorked()), "this month", "accent"),
                new Tile("Missed", count(r.missedShifts()), "shifts", r.missedShifts() == 0 ? "ok" : "bad"),
                new Tile("Checkpoint scans", count(r.checkpointScans()), "logged", "info"),
                new Tile("Incidents", count(r.incidentsLogged()), "reported", "neutral"))));

        b.append(section(1, "Shifts"));
        List<Share> shifts = new ArrayList<>(List.of(new Share("Completed", r.completedShifts(), "ok"),
                new Share("Missed", r.missedShifts(), "bad"), new Share("Pulled early", r.pulledShifts(), "warn"),
                new Share("Cancelled", r.cancelledShifts(), "neutral")));
        if (open > 0) shifts.add(new Share("Open or upcoming", open, "info"));
        b.append(shares(shifts));

        b.append(section(2, "By site"));
        if (r.siteBreakdown().isEmpty()) {
            b.append(muted("No shifts at any site this month."));
        } else {
            List<List<String>> rows = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (var s : r.siteBreakdown()) {
                double p = s.totalShifts() == 0 ? 0 : 100.0 * s.completedShifts() / s.totalShifts();
                rows.add(List.of(t(s.siteName()), t(count(s.totalShifts())), t(count(s.completedShifts())), t(count(s.missedShifts())),
                        t(count(s.pulledShifts())), bar(p, coverageTone(p)), t(pct(p)), t(hours(s.hoursWorked()))));
                tones.add(s.missedShifts() > 0 ? "warn" : null);
            }
            b.append(table(List.of("Site", "Shifts", "Done", "Missed", "Pulled", "Attendance", "", "Hours"),
                    new int[]{30, 9, 8, 9, 9, 17, 8, 10}, new boolean[]{false, true, true, true, true, false, true, true}, rows, tones));
        }

        b.append(section(3, "Acknowledgement"));
        b.append("<p class=\"small\">Signed by the guard to confirm they have seen this report, not that they agree with it.</p>");
        b.append(signOff(List.of("Supervisor", "Guard")));

        return page(new Page("Attendance " + r.guardName() + " " + month, false, CONFIDENTIAL, "ink",
                "Guard attendance \u00b7 " + r.guardName() + " \u00b7 " + month, "ATT-" + compactMonth(r.month()),
                issued(ctx.issuedAt(), ctx.zone()), null, "Figures for " + month + " in company time"), ctx.brand(), b.toString());
    }

    // \u2550\u2550 6. Monthly security summary \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String monthlySummary(Ctx ctx, MonthlySummaryReport r) {
        String month = monthName(r.month());
        int open = Math.max(0, r.totalShifts() - r.completedShifts() - r.missedShifts() - r.pulledShifts());
        long sitesBelow = r.siteSummaries().stream().filter(s -> s.totalShifts() > 0 && s.coverageRatePct() < 95).count();

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Monthly security summary", "All sites", month,
                List.of(new Chip("Coverage " + pct(r.overallCompletionRatePct()), coverageTone(r.overallCompletionRatePct())))));
        b.append(tiles(List.of(
                new Tile("Coverage", pct(r.overallCompletionRatePct()), r.completedShifts() + " of " + r.totalShifts() + " shifts", coverageTone(r.overallCompletionRatePct())),
                new Tile("Guard hours", hours(r.totalGuardHours()), "all sites", "accent"),
                new Tile("Active guards", count(r.activeGuards()), "worked this month", "info"),
                new Tile("Missed shifts", count(r.missedShifts()), sitesBelow == 0 ? "every site on target" : plural(sitesBelow, "site", "sites") + " below 95%",
                        r.missedShifts() == 0 ? "ok" : "bad"),
                new Tile("Incidents", count(r.totalIncidents()), "reported", r.totalIncidents() == 0 ? "ok" : "warn"))));

        b.append("<table style=\"margin-top:4pt\"><tr><td style=\"width:49%;padding-right:12pt\">");
        b.append(section(1, "Shift coverage"));
        List<Share> shifts = new ArrayList<>(List.of(new Share("Completed", r.completedShifts(), "ok"),
                new Share("Missed", r.missedShifts(), "bad"), new Share("Pulled early", r.pulledShifts(), "warn")));
        if (open > 0) shifts.add(new Share("Other", open, "neutral"));
        b.append(shares(shifts));
        b.append("</td><td style=\"width:51%;padding-left:12pt\">");
        b.append(section(2, "Incidents by severity"));
        b.append(severityBlock(r.incidentsBySeverity(), "No incidents were reported at any site in " + month + "."));
        b.append("</td></tr></table>");

        b.append(section(3, "Site by site"));
        if (r.siteSummaries().isEmpty()) {
            b.append(muted("No site had shifts this month."));
        } else {
            List<MonthlySummaryReport.SiteSummary> sites = new ArrayList<>(r.siteSummaries());
            sites.sort(Comparator.comparingDouble(MonthlySummaryReport.SiteSummary::coverageRatePct)
                    .thenComparing(MonthlySummaryReport.SiteSummary::siteName, Comparator.nullsLast(String::compareToIgnoreCase)));
            List<List<String>> rows = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (var s : sites) {
                rows.add(List.of(t(s.siteName()), t(count(s.totalShifts())), t(count(s.completedShifts())), t(count(s.missedShifts())),
                        t(count(s.pulledShifts())), bar(s.coverageRatePct(), coverageTone(s.coverageRatePct())), t(pct(s.coverageRatePct())),
                        t(hours(s.guardHours())), t(count(s.incidents()))));
                tones.add(s.totalShifts() > 0 && s.coverageRatePct() < 85 ? "bad" : s.totalShifts() > 0 && s.coverageRatePct() < 95 ? "warn" : null);
            }
            b.append(table(List.of("Site", "Shifts", "Done", "Missed", "Pulled", "Coverage", "", "Hours", "Incidents"),
                    new int[]{28, 8, 8, 8, 8, 15, 8, 9, 8}, new boolean[]{false, true, true, true, true, false, true, true, true}, rows, tones));
            b.append("<p class=\"small\">Sites are listed lowest coverage first. Amber rows are below 95%, red rows below 85%.</p>");
        }

        b.append(section(4, "Sign-off"));
        b.append(signOff(List.of("Operations manager", "Managing director")));

        return page(new Page("Monthly security summary " + month, false, null, null, "Monthly security summary \u00b7 " + month,
                "SUM-" + compactMonth(r.month()), issued(ctx.issuedAt(), ctx.zone()), null, "Figures for " + month + " in company time"),
                ctx.brand(), b.toString());
    }

    static String coverageTone(double pct) {
        if (Double.isNaN(pct)) return "neutral";
        return pct >= 95 ? "ok" : pct >= 85 ? "warn" : "bad";
    }

    private static String severityBlock(Map<String, Long> bySeverity, String none) {
        long total = bySeverity == null ? 0 : bySeverity.values().stream().mapToLong(Long::longValue).sum();
        if (total == 0) return callout("ok", "No incidents", none);
        List<Share> s = new ArrayList<>();
        for (String k : List.of("CRITICAL", "HIGH", "MEDIUM", "LOW")) {
            Long n = bySeverity.get(k);
            if (n != null && n > 0) s.add(new Share(human(k), n, severityTone(k)));
        }
        for (var e : bySeverity.entrySet())
            if (!List.of("CRITICAL", "HIGH", "MEDIUM", "LOW").contains(e.getKey()) && e.getValue() > 0)
                s.add(new Share(human(e.getKey()), e.getValue(), "neutral"));
        return shares(s);
    }

    // \u2550\u2550 7\u20138. Checkpoint labels \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String checkpointLabel(Ctx ctx, QrLabel l) {
        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Patrol checkpoint label", l.checkpointName(), l.siteName(), List.of(new Chip("Signed QR", "info"))));
        b.append("<table style=\"margin-top:14pt\"><tr><td style=\"width:20%\"></td><td style=\"width:60%\">");
        b.append(label(ctx, l, "72mm"));
        b.append("</td><td style=\"width:20%\"></td></tr></table>");
        b.append(mountingGuide(true));
        return page(new Page("Checkpoint " + l.checkpointName(), false, null, null, "Checkpoint label \u00b7 " + l.siteName(),
                null, issued(ctx.issuedAt(), ctx.zone()), null, null), ctx.brand(), b.toString());
    }

    public static String checkpointSheet(Ctx ctx, String siteName, List<QrLabel> labels) {
        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Patrol checkpoint labels", siteName, plural(labels.size(), "checkpoint", "checkpoints") + " \u00b7 cut along the dashed lines",
                List.of(new Chip("Signed QR", "info"))));
        if (labels.isEmpty()) {
            b.append(callout("warn", "Nothing to print", "This site has no active checkpoints yet. Add checkpoints under Sites, then print again."));
        } else {
            b.append("<table class=\"labels\" style=\"margin-top:10pt\">");
            for (int i = 0; i < labels.size(); i += 2) {
                b.append("<tr><td class=\"lcell\">").append(label(ctx, labels.get(i), "44mm")).append("</td><td class=\"lcell\">");
                if (i + 1 < labels.size()) b.append(label(ctx, labels.get(i + 1), "44mm"));
                b.append("</td></tr>");
            }
            b.append("</table>");
        }
        b.append(mountingGuide(false));
        return page(new Page("Checkpoint labels " + siteName, false, null, null, "Checkpoint labels \u00b7 " + siteName,
                null, issued(ctx.issuedAt(), ctx.zone()), null, null), ctx.brand(), b.toString());
    }

    private static String label(Ctx ctx, QrLabel l, String qrSize) {
        StringBuilder h = new StringBuilder("<div class=\"label\">");
        h.append("<div class=\"label-top\">Patrol checkpoint</div>");
        h.append("<div class=\"label-body\">");
        h.append("<span class=\"lnum\">").append(String.format(Locale.ROOT, "%02d", l.number())).append("</span>");
        h.append("<img class=\"qr\" src=\"").append(l.qrDataUri()).append("\" style=\"width:").append(qrSize).append(";height:").append(qrSize).append("\" alt=\"\"/>");
        h.append("<div class=\"lname\">").append(esc(l.checkpointName())).append("</div>");
        h.append("<div class=\"lsite\">").append(esc(l.siteName())).append("</div>");
        if (!blank(l.description())) h.append("<div class=\"ldesc\">").append(esc(l.description())).append("</div>");
        h.append("</div><div class=\"lfoot\"><span class=\"b\">").append(esc(ctx.company().name())).append("</span><br/>Scan with the guard app on every patrol")
                .append(l.hasNfc() ? " &#183; NFC tag fitted" : "").append(". Report a damaged label to your supervisor.</div>");
        h.append("</div>");
        return h.toString();
    }

    private static String mountingGuide(boolean single) {
        String text = "Mount labels 1.2 to 1.5 m above the ground, under cover or laminated, where a guard has to be standing to scan them. "
                + "Do not mount them where they can be photographed from outside the site.\n\n"
                + "Each code is signed for its checkpoint. If a label is copied or damaged, regenerate the code under Sites and replace the label; "
                + "remove the old label once the new one is up.";
        return callout("info", single ? "Placing this label" : "Placing the labels", text);
    }

    // \u2550\u2550 9. Close protection vetting record \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String cpVetting(Ctx ctx, Principal p, List<Vetting> checks, Declined declined) {
        long clear = checks.stream().filter(v -> "CLEAR".equalsIgnoreCase(v.result())).count();
        long hits = checks.stream().filter(v -> "HIT".equalsIgnoreCase(v.result())).count();
        long pending = checks.stream().filter(v -> "PENDING".equalsIgnoreCase(v.result())).count();
        long overdue = checks.stream().filter(v -> v.nextReview() != null && v.nextReview().isBefore(ctx.today())).count();
        LocalDate oldestOverdue = checks.stream().map(Vetting::nextReview).filter(d -> d != null && d.isBefore(ctx.today()))
                .min(Comparator.naturalOrder()).orElse(null);
        LocalDate nextDue = checks.stream().map(Vetting::nextReview).filter(d -> d != null && !d.isBefore(ctx.today()))
                .min(Comparator.naturalOrder()).orElse(null);

        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Close protection vetting record", orDash(p.codename()), "Principal: " + orDash(p.fullName()),
                List.of(new Chip(human(p.vettingStatus()), vettingTone(p.vettingStatus())),
                        new Chip(human(p.threatLevel()) + " threat", threatTone(p.threatLevel())))));
        b.append(facts(List.of(
                new Fact("Codename", p.codename()),
                new Fact("Threat level", human(p.threatLevel())),
                new Fact("Vetting status", human(p.vettingStatus())),
                new Fact("Record", p.active() ? "Active" : "Deactivated"))));

        if (declined != null)
            b.append(callout("bad", "Engagement declined",
                    "The company declined to protect this principal on " + orDash(date(declined.declinedAt())) + ". Reason recorded: "
                            + orDash(declined.reason()) + "\nThe intelligence behind the decision is held separately and is not part of this record."));

        b.append(tiles(List.of(
                new Tile("Checks", count(checks.size()), "on record", "accent"),
                new Tile("Clear", count(clear), "no adverse finding", "ok"),
                new Tile("Hits", count(hits), "adverse finding", hits == 0 ? "neutral" : "bad"),
                new Tile("Pending", count(pending), "awaiting result", pending == 0 ? "neutral" : "warn"),
                overdue == 0 ? new Tile("Next review", nextDue == null ? "\u2013" : date(nextDue), "none overdue", "info")
                             : new Tile("Reviews overdue", count(overdue), "oldest due " + date(oldestOverdue), "bad"))));

        b.append(section(1, "Vetting checks"));
        if (checks.isEmpty()) {
            b.append(muted("No vetting checks have been recorded for this principal."));
        } else {
            List<List<String>> rows = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (Vetting v : checks) {
                boolean late = v.nextReview() != null && v.nextReview().isBefore(ctx.today());
                rows.add(List.of(t(vettingType(v.type())), chip(human(v.result()), resultTone(v.result())), t(v.conductedBy()),
                        t(date(v.conductedAt())), late ? two(date(v.nextReview()), "Overdue") : t(date(v.nextReview())), t(v.reportRef())));
                tones.add("HIT".equalsIgnoreCase(v.result()) ? "bad" : late ? "warn" : null);
            }
            b.append(table(List.of("Check", "Result", "Conducted by", "Date", "Next review", "Report ref"),
                    new int[]{22, 12, 22, 14, 14, 16}, new boolean[]{false, false, false, false, false, false}, rows, tones));
        }

        b.append(callout("neutral", "Left out on purpose",
                "Medical notes, known threats and the detail behind any declined engagement are not printed on this record. "
                        + "They stay in the system, visible only to people cleared for them."));
        b.append(section(2, "Sign-off"));
        b.append(signOff(List.of("Vetting officer", "Operations manager")));

        return page(new Page("Vetting record " + orDash(p.codename()), false, "RESTRICTED \u00b7 CLOSE PROTECTION", "critical",
                "Vetting record \u00b7 " + orDash(p.codename()), "CPV-" + orDash(p.codename()).toUpperCase(Locale.ROOT).replace(' ', '-'),
                issued(ctx.issuedAt(), ctx.zone()), null, "Need to know only"), ctx.brand(), b.toString());
    }

    static String vettingType(String type) {
        return switch (type == null ? "" : type) {
            case "PEP_CHECK" -> "PEP check (politically exposed person)";
            case "SANCTIONS_SCREENING" -> "Sanctions screening";
            case "SOURCE_OF_FUNDS" -> "Source of funds";
            default -> human(type);
        };
    }

    static String vettingTone(String s) {
        String v = s == null ? "" : s.toUpperCase(Locale.ROOT);
        if (v.contains("CLEAR") || v.equals("VETTED") || v.equals("APPROVED")) return "ok";
        if (v.contains("HIT") || v.contains("DECLIN") || v.contains("FAIL") || v.contains("REJECT")) return "bad";
        if (v.contains("PEND") || v.contains("PROGRESS") || v.contains("REVIEW")) return "warn";
        return "neutral";
    }

    static String threatTone(String s) {
        return switch (s == null ? "" : s.toUpperCase(Locale.ROOT)) {
            case "CRITICAL", "EXTREME", "SEVERE" -> "critical";
            case "HIGH" -> "bad";
            case "MEDIUM", "ELEVATED" -> "warn";
            default -> "neutral";
        };
    }

    static String resultTone(String s) {
        return switch (s == null ? "" : s.toUpperCase(Locale.ROOT)) {
            case "CLEAR" -> "ok";
            case "HIT" -> "bad";
            case "PENDING" -> "warn";
            default -> "neutral";
        };
    }

    // \u2550\u2550 10. Site access register \u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550

    public static String siteAccess(Ctx ctx, SiteAccessReport r) {
        String month = monthName(r.month());
        StringBuilder b = new StringBuilder();
        b.append(letterhead(ctx.brand(), ctx.company()));
        b.append(titleBlock("Site access register", r.siteName(), month,
                List.of(r.overstayed() > 0 ? new Chip(r.overstayed() + " overstayed", "bad") : new Chip("No overstays", "ok"))));
        b.append(tiles(List.of(
                new Tile("Entries", count(r.totalEntries()), "this month", "accent"),
                new Tile("On site now", count(r.currentlyOnSite()), "not signed out", r.currentlyOnSite() == 0 ? "neutral" : "info"),
                new Tile("Signed out", count(r.departed()), "left the site", "ok"),
                new Tile("Overstayed", count(r.overstayed()), "past their expected time", r.overstayed() == 0 ? "ok" : "bad"))));

        if (!r.entriesByType().isEmpty()) {
            List<Share> s = new ArrayList<>();
            r.entriesByType().entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .forEach(e -> s.add(new Share(human(e.getKey()), e.getValue(), "neutral")));
            b.append("<div style=\"margin-top:8pt\"><span class=\"lbl\">Entries by type</span> ").append(chipRow(s)).append("</div>");
        }

        b.append(section(1, "Register"));
        if (r.entries().isEmpty()) {
            b.append(muted("No one was signed in at this site this month."));
        } else {
            List<List<String>> rows = new ArrayList<>();
            List<String> tones = new ArrayList<>();
            for (var e : r.entries()) {
                String st = e.status() == null ? "" : e.status().toUpperCase(Locale.ROOT);
                rows.add(List.of(t(human(e.entryType())), t(e.personName()), t(e.company()), t(e.vehicleRegistration()),
                        t(e.accessPointName()), t(stamp(e.loggedInAt(), ctx)),
                        e.loggedOutAt() == null ? t("Still on site") : t(sameDay(e, ctx) ? time(e.loggedOutAt(), ctx.zone()) : stamp(e.loggedOutAt(), ctx)),
                        t(between(e.loggedInAt(), e.loggedOutAt())), chip(human(st), accessTone(st))));
                tones.add(st.contains("OVERSTAY") ? "bad" : null);
            }
            b.append(table(List.of("Type", "Person", "Company", "Vehicle", "Entry point", "Signed in", "Signed out", "On site", "Status"),
                    new int[]{9, 15, 15, 10, 12, 10, 9, 9, 11}, new boolean[]{false, false, false, false, false, false, false, true, false}, rows, tones));
        }

        b.append(callout("info", "Personal information",
                "This register holds personal information collected to keep the site secure. Keep it confidential, share it only with the client "
                        + "and the security provider, and destroy printed copies when they are no longer needed. ID numbers are never printed."));
        b.append(section(2, "Sign-off"));
        b.append(signOff(List.of("Site supervisor", "Client representative")));

        return page(new Page("Site access register " + r.siteName() + " " + month, true, "CONFIDENTIAL \u00b7 PERSONAL INFORMATION", "ink",
                "Site access register \u00b7 " + r.siteName() + " \u00b7 " + month, "ACC-" + compactMonth(r.month()),
                issued(ctx.issuedAt(), ctx.zone()), null, "Times in company time"), ctx.brand(), b.toString());
    }

    /** "2 Nov 07:00". */
    private static String stamp(java.time.Instant at, Ctx ctx) {
        return at == null ? "" : dayMonth(at, ctx.zone()) + " " + time(at, ctx.zone());
    }

    private static boolean sameDay(SiteAccessReport.EntryLine e, Ctx ctx) {
        return e.loggedInAt() != null && e.loggedOutAt() != null
                && e.loggedInAt().atZone(ctx.zone()).toLocalDate().equals(e.loggedOutAt().atZone(ctx.zone()).toLocalDate());
    }

    static String accessTone(String status) {
        if (status.contains("OVERSTAY")) return "bad";
        if (status.contains("ON_SITE") || status.equals("IN") || status.equals("ACTIVE")) return "info";
        if (status.contains("DEPART") || status.contains("OUT")) return "ok";
        if (status.contains("DENIED") || status.contains("REFUSED")) return "critical";
        return "neutral";
    }

    // \u2500\u2500 shared \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500

    static String shortId(java.util.UUID id) {
        return id == null ? "" : id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /** "2026-12" \u2192 "December 2026"; anything else unchanged. */
    static String monthName(String month) {
        if (blank(month)) return "";
        try {
            return YearMonth.parse(month.trim()).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        } catch (Exception e) {
            return month;
        }
    }

    /** "2026-12" \u2192 "202612". */
    static String compactMonth(String month) {
        return blank(month) ? "" : month.replaceAll("[^0-9A-Za-z]", "");
    }
}
