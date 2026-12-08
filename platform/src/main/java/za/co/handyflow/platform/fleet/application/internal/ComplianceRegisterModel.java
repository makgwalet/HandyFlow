package za.co.handyflow.platform.fleet.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The fleet compliance register: one row per vehicle, one cell per compliance item, worst vehicles first.
 * It is built from the same item list the vehicle compliance board shows, so the two cannot disagree.
 */
public record ComplianceRegisterModel(
        String company, String docNumber, String asAt, String headline, String headlineTone,
        int vehicleCount, int expiredItems, int expiredVehicles, int dueItems, int dueVehicles, int compliantVehicles,
        boolean truncated, List<Row> rows, String issued, String fingerprint, String footerText) {

    /** A cell: tone is bad, warn, good or none; two short lines of text. */
    public record Cell(String tone, String line1, String line2) {}

    public record Row(String registration, String vehicle, Cell disc, Cell roadworthy, Cell insurance,
                      Cell tracking, Cell service, Cell inspection, String overall, String overallTone) {}

    /** One item of a vehicle's compliance board in plain form. Status is a ComplianceStatus name. */
    public record Item(String key, String status, LocalDate expiry, Long days, String detail) {}

    public record VehicleIn(String registration, String vehicle, String overallStatus, List<Item> items) {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final List<String> ORDER = List.of("EXPIRED", "MISSING", "DUE", "EXPIRING_SOON", "VALID", "NOT_APPLICABLE");
    static final int MAX_VEHICLES = 300;

    public static ComplianceRegisterModel of(String company, List<VehicleIn> vehicles, boolean truncated, ZonedDateTime now) {
        List<VehicleIn> sorted = vehicles.stream()
                .sorted(Comparator.comparingInt((VehicleIn v) -> rank(v.overallStatus())).thenComparing(VehicleIn::registration))
                .toList();
        int expiredItems = 0, dueItems = 0, expiredVehicles = 0, dueVehicles = 0, compliant = 0;
        for (VehicleIn v : sorted) {
            int bad = 0, soon = 0;
            for (Item i : v.items()) {
                if (i.status().equals("EXPIRED") || i.status().equals("MISSING")) bad++;
                else if (i.status().equals("DUE") || i.status().equals("EXPIRING_SOON")) soon++;
            }
            expiredItems += bad; dueItems += soon;
            if (bad > 0) expiredVehicles++;
            if (soon > 0) dueVehicles++;
            if (bad == 0 && soon == 0) compliant++;
        }
        List<Row> rows = sorted.stream().map(v -> new Row(v.registration(), v.vehicle(),
                cell(v, "LICENCE_DISC", true), cell(v, "ROADWORTHY", true), cell(v, "INSURANCE", true),
                cell(v, "TRACKING", false), cell(v, "SERVICE", false), cell(v, "INSPECTION", false),
                overallLabel(v.overallStatus()), tone(v.overallStatus()))).toList();

        String headline = expiredVehicles > 0
                ? expiredVehicles + (expiredVehicles == 1 ? " VEHICLE NON-COMPLIANT" : " VEHICLES NON-COMPLIANT")
                : dueVehicles > 0 ? dueVehicles + (dueVehicles == 1 ? " VEHICLE DUE SOON" : " VEHICLES DUE SOON") : "ALL VEHICLES COMPLIANT";
        String tone = expiredVehicles > 0 ? "bad" : dueVehicles > 0 ? "warn" : "good";
        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        String doc = "CMP-" + now.withZoneSameInstant(SAST).toLocalDate();
        String fp = fingerprint(doc, sorted.size(), expiredItems, dueItems, compliant);
        return new ComplianceRegisterModel(company, doc, issued, headline, tone, sorted.size(), expiredItems, expiredVehicles,
                dueItems, dueVehicles, compliant, truncated, rows, issued, fp,
                doc + " · Issued " + issued + " SAST · Fingerprint " + fp);
    }

    private static Cell cell(VehicleIn v, String key, boolean expiryItem) {
        Item i = v.items().stream().filter(x -> x.key().equals(key)).findFirst().orElse(null);
        if (i == null || i.status().equals("NOT_APPLICABLE")) return new Cell("none", "—", "not required");
        if (i.status().equals("MISSING")) return new Cell("bad", "—", shorten(i.detail(), "not recorded"));
        if (expiryItem) {
            String date = i.expiry() == null ? "—" : i.expiry().format(DAY);
            long d = i.days() == null ? 0 : i.days();
            return switch (i.status()) {
                case "EXPIRED" -> new Cell("bad", date, "expired " + Math.abs(d) + (Math.abs(d) == 1 ? " day" : " days"));
                case "EXPIRING_SOON" -> new Cell("warn", date, d == 0 ? "today" : "in " + d + (d == 1 ? " day" : " days"));
                default -> new Cell("good", date, "valid");
            };
        }
        return switch (i.status()) {
            case "DUE" -> new Cell("warn", "Due", shorten(i.detail(), ""));
            case "EXPIRED" -> new Cell("bad", "Overdue", shorten(i.detail(), ""));
            default -> new Cell("good", "OK", shorten(i.detail(), ""));
        };
    }

    private static String shorten(String s, String fallback) {
        if (s == null || s.isBlank()) return fallback;
        return s.length() <= 48 ? s : s.substring(0, 45) + "...";
    }

    static String overallLabel(String s) {
        return switch (s) {
            case "EXPIRED", "MISSING" -> "NON-COMPLIANT";
            case "DUE", "EXPIRING_SOON" -> "DUE SOON";
            case "VALID" -> "COMPLIANT";
            default -> "—";
        };
    }

    static String tone(String s) {
        return switch (s) { case "EXPIRED", "MISSING" -> "bad"; case "DUE", "EXPIRING_SOON" -> "warn"; case "VALID" -> "good"; default -> "none"; };
    }

    private static int rank(String s) { int i = ORDER.indexOf(s); return i < 0 ? ORDER.size() : i; }

    private static String fingerprint(String doc, int n, int a, int b, int c) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((doc + "|" + n + "|" + a + "|" + b + "|" + c).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
