package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the Projects PDF templates print. Everything is already text, formatted the South African way (date, Rand, SAST),
 * so the templates only place it and the choices below can be tested without a PDF engine.
 */
public final class ProjectDocModels {
    private ProjectDocModels() {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH);

    public record Kv(String label, String value) {}

    /** Letterhead: company, document kind, number, project line and the key-facts strip. */
    public record Head(String company, String kind, String number, String subtitle, List<Kv> meta,
                       String footerLine, String issuedLine) {
        public boolean hasSubtitle() { return subtitle != null && !subtitle.isBlank(); }
    }

    public record Section(String title, String text) {}

    public record RiskRow(String number, String title, String category, String probability, String impact, String score,
                          String rating, String tone, String mitigation, String owner, String ohsa) {}
    public record RiskDoc(Head head, String summary, List<RiskRow> rows) {}

    public record SnagRow(String number, String title, String severity, String tone, String status, String location,
                          String assignedTo, String due) {}
    public record SnagDoc(Head head, String summary, List<SnagRow> rows) {}

    public record DiaryDoc(Head head, List<Section> sections, List<String> signers) {}

    public record ChangeDoc(Head head, List<Section> sections, String costImpact, String costTone,
                            String scheduleImpact, String scheduleTone, String approvedBy, List<String> signers) {}

    // ── formatting ────────────────────────────────────────────────────────────

    public static String date(LocalDate d) { return d == null ? "—" : DATE.format(d); }

    public static String dash(String s) { return s == null || s.isBlank() ? "—" : s.trim(); }

    /** R 12 345.60, with a minus sign for credits. */
    public static String rand(BigDecimal v) {
        if (v == null) return "—";
        String s = String.format(Locale.ENGLISH, "%,.2f", v.abs()).replace(',', ' ');
        return (v.signum() < 0 ? "-R " : "R ") + s;
    }

    public static String workingDays(int n) { return n + (Math.abs(n) == 1 ? " working day" : " working days"); }

    public static String days(int n) { return n + (Math.abs(n) == 1 ? " day" : " days"); }

    static String issued(ZonedDateTime now) { return "Issued " + STAMP.format(now) + " SAST"; }

    /** Red = urgent, amber = watch, green = fine, neutral = anything else. Fixed colours: red means the same on every tenant. */
    public static String tone(String level) {
        return switch (level == null ? "" : level.toUpperCase(Locale.ROOT)) {
            case "RED", "CRITICAL", "HIGH" -> "bad";
            case "AMBER", "MEDIUM", "MAJOR" -> "warn";
            case "GREEN", "LOW", "MINOR" -> "ok";
            default -> "neutral";
        };
    }

    private static Head head(String company, String kind, String number, String subtitle, List<Kv> meta,
                             String projectNumber, ZonedDateTime now) {
        return new Head(company, kind, number, subtitle, meta,
                company + (projectNumber == null ? "" : " · " + projectNumber), issued(now));
    }

    public static String projectLine(String projectNumber, String client, String site) {
        List<String> p = new ArrayList<>();
        for (String s : new String[]{projectNumber, client, site}) if (s != null && !s.isBlank()) p.add(s.trim());
        return String.join(" · ", p);
    }

    // ── builders ──────────────────────────────────────────────────────────────

    public record RiskIn(String number, String title, String category, int probability, int impact, String rating,
                         String status, String mitigation, String owner, boolean ohsa) {}

    public static RiskDoc risks(String company, String projectName, String projectNumber, String client, String site,
                                List<RiskIn> in, ZonedDateTime now) {
        long red = open(in, "RED"), amber = open(in, "AMBER"), green = open(in, "GREEN");
        List<RiskRow> rows = in.stream().map(r -> new RiskRow(dash(r.number()), r.title(), dash(r.category()),
                String.valueOf(r.probability()), String.valueOf(r.impact()), String.valueOf(r.probability() * r.impact()),
                dash(r.rating()), tone(r.rating()), dash(r.mitigation()), dash(r.owner()), r.ohsa() ? "Yes" : "")).toList();
        Head h = head(company, "Risk Register", projectName, projectLine(projectNumber, client, site),
                List.of(new Kv("Project", projectName), new Kv("Risks", String.valueOf(in.size())),
                        new Kv("Open", red + " red · " + amber + " amber · " + green + " green"), new Kv("Date", date(now.toLocalDate()))),
                projectNumber, now);
        return new RiskDoc(h, red + " red, " + amber + " amber and " + green + " green risks are open.", rows);
    }

    private static long open(List<RiskIn> in, String rating) {
        return in.stream().filter(r -> rating.equals(r.rating()) && "OPEN".equals(r.status())).count();
    }

    public record SnagIn(String number, String title, String severity, String status, String location, String assignedTo, LocalDate due) {}

    public static SnagDoc snags(String company, String projectName, String projectNumber, String client, String site,
                                List<SnagIn> in, ZonedDateTime now) {
        long open = in.stream().filter(s -> "OPEN".equals(s.status()) || "IN_PROGRESS".equals(s.status())).count();
        List<SnagRow> rows = in.stream().map(s -> new SnagRow(dash(s.number()), s.title(), dash(s.severity()), tone(s.severity()),
                dash(s.status()), dash(s.location()), dash(s.assignedTo()), date(s.due()))).toList();
        Head h = head(company, "Snag List", projectName, projectLine(projectNumber, client, site),
                List.of(new Kv("Project", projectName), new Kv("Items", String.valueOf(in.size())),
                        new Kv("Still open", String.valueOf(open)), new Kv("Date", date(now.toLocalDate()))), projectNumber, now);
        return new SnagDoc(h, in.size() + " items, " + open + " still open.", rows);
    }

    public record DiaryIn(LocalDate date, String submittedBy, int present, Integer planned, String weather, BigDecimal tempC,
                          String work, String progress, String issues, String incidents, String toolbox, String equipment, String visitors) {}

    public static DiaryDoc diary(String company, String projectName, String projectNumber, String client, String site,
                                 DiaryIn d, ZonedDateTime now) {
        Head h = head(company, "Daily Site Diary", date(d.date()), projectLine(projectNumber, client, site),
                List.of(new Kv("Project", projectName), new Kv("Submitted by", dash(d.submittedBy())),
                        new Kv("Workers", d.present() + (d.planned() == null ? "" : " of " + d.planned() + " planned")),
                        new Kv("Weather", dash(d.weather()) + (d.tempC() == null ? "" : ", " + d.tempC().stripTrailingZeros().toPlainString() + " °C"))), projectNumber, now);
        List<Section> s = new ArrayList<>();
        add(s, "Work done", d.work()); add(s, "Progress", d.progress()); add(s, "Issues and non-conformances", d.issues());
        add(s, "Incidents", d.incidents()); add(s, "Toolbox talk", d.toolbox()); add(s, "Equipment", d.equipment()); add(s, "Visitors", d.visitors());
        return new DiaryDoc(h, s, List.of("Site supervisor", "Project manager", "Client representative"));
    }

    public record ChangeIn(String number, String title, String status, String description, String reason, BigDecimal costImpact,
                           int scheduleDays, String approvedBy) {}

    public static ChangeDoc change(String company, String projectName, String projectNumber, String client, String site,
                                   ChangeIn c, ZonedDateTime now) {
        Head h = head(company, "Change Order", c.number(), projectLine(projectNumber, client, site),
                List.of(new Kv("Project", projectName), new Kv("Title", dash(c.title())), new Kv("Status", dash(c.status())),
                        new Kv("Date", date(now.toLocalDate()))), projectNumber, now);
        List<Section> s = new ArrayList<>();
        add(s, "Description", c.description()); add(s, "Reason", c.reason());
        boolean approved = "APPROVED".equals(c.status());
        return new ChangeDoc(h, s, rand(c.costImpact()), c.costImpact() != null && c.costImpact().signum() > 0 ? "bad" : "ok",
                workingDays(c.scheduleDays()), c.scheduleDays() > 0 ? "warn" : "ok",
                approved ? dash(c.approvedBy()) : null,
                List.of("Prepared by", "Project manager", approved ? "Approved by (approved)" : "Approved by"));
    }

    private static void add(List<Section> list, String title, String text) {
        if (text != null && !text.isBlank()) list.add(new Section(title, text.trim()));
    }
}
