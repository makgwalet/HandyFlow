package za.co.handyflow.platform.fleet.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everything the vehicle inspection report shows, worked out and formatted. The headline is the verdict a driver and a
 * foreman need: SAFE TO USE, DEFECTS FOUND, or NOT SAFE (a failed item marked as a safety item).
 */
public record InspectionReportModel(
        String company, String docNumber, String template, String headline, String headlineTone,
        String type, String started, String completed, String odometer, String inspector, String driver,
        String registration, String vehicle, String vin, String licenceDisc,
        int passCount, int failCount, int naCount, int pendingCount, int checkedCount,
        List<DefectRow> defects, List<Group> groups, String remarks,
        String signedBy, String signedAt, String signatureDataUri,
        List<PhotoView> photos, String issued, String fingerprint, String footerText) {

    /** Photographs three to a row, so the template needs no arithmetic. */
    public List<List<PhotoView>> photoRows() {
        List<List<PhotoView>> rows = new ArrayList<>();
        for (int i = 0; i < photos.size(); i += 3) rows.add(photos.subList(i, Math.min(i + 3, photos.size())));
        return rows;
    }

    public record DefectRow(String ref, String item, String severity, String description) {}

    public record Check(String label, boolean safety, String outcome, String comment) {}

    public record Group(String title, List<Check> checks) {}

    public record PhotoView(String caption, String dataUri) {}

    /** The plain facts. Severity and outcome are enum names; missing values are null. */
    public record Item(String section, String label, String severity, String outcome, String comment) {}

    public record Defect(String ref, String title, String severity, String description, String itemLabel) {}

    public record Input(
            String company, String inspectionId, String template, String type, String verdict, String status,
            Instant started, Instant completed, Integer odometer, String inspector, String driver,
            String registration, String vehicle, String vin, java.time.LocalDate licenceDiscExpiry,
            List<Item> items, List<Defect> defects, String notes,
            String signerName, Instant signedAt, String signatureDataUri, List<PhotoView> photos) {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    public static InspectionReportModel of(Input in, ZonedDateTime now) {
        int pass = 0, fail = 0, na = 0, pending = 0;
        boolean safetyFail = false;
        Map<String, List<Check>> byGroup = new LinkedHashMap<>();
        for (Item it : in.items()) {
            String outcome = it.outcome() == null ? "PENDING" : it.outcome();
            switch (outcome) {
                case "PASS" -> pass++;
                case "FAIL" -> { fail++; if (isSafety(it.severity())) safetyFail = true; }
                case "NOT_APPLICABLE" -> na++;
                default -> pending++;
            }
            byGroup.computeIfAbsent(it.section() == null || it.section().isBlank() ? "General" : it.section(), k -> new ArrayList<>())
                    .add(new Check(it.label(), isSafety(it.severity()), outcomeLabel(outcome), it.comment() == null ? "" : it.comment()));
        }
        List<Group> groups = byGroup.entrySet().stream().map(e -> new Group(e.getKey(), List.copyOf(e.getValue()))).toList();

        String headline;
        String tone;
        if (in.completed() == null) { headline = "IN PROGRESS"; tone = "neutral"; }
        else if (safetyFail) { headline = "NOT SAFE — REPAIR BEFORE USE"; tone = "bad"; }
        else if (fail > 0 || "FAIL".equals(in.verdict())) { headline = "DEFECTS FOUND"; tone = "warn"; }
        else { headline = "SAFE TO USE"; tone = "good"; }

        List<DefectRow> defects = in.defects().stream().map(d -> new DefectRow(
                d.ref(), d.itemLabel() == null ? d.title() : d.itemLabel(), severityLabel(d.severity()),
                d.description() == null ? "" : d.description())).toList();

        String docNumber = "INS-" + (in.started() == null ? now.getYear() : in.started().atZone(SAST).getYear())
                + "-" + in.inspectionId().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        String fp = fingerprint(docNumber, pass, fail, na, in.defects().size());
        return new InspectionReportModel(in.company(), docNumber, nz(in.template()), headline, tone,
                typeLabel(in.type()),
                in.started() == null ? "—" : in.started().atZone(SAST).format(STAMP),
                in.completed() == null ? "—" : in.completed().atZone(SAST).format(STAMP),
                in.odometer() == null ? "—" : String.format(Locale.ENGLISH, "%,d km", in.odometer()).replace(',', ' '),
                nz(in.inspector()), in.driver() == null ? "—" : in.driver(),
                nz(in.registration()), nz(in.vehicle()), nz(in.vin()),
                in.licenceDiscExpiry() == null ? "—" : "Valid to " + in.licenceDiscExpiry().format(DAY),
                pass, fail, na, pending, pass + fail + na,
                defects, groups, nz(in.notes()),
                nz(in.signerName()), in.signedAt() == null ? "" : in.signedAt().atZone(SAST).format(STAMP),
                in.signatureDataUri(), in.photos(), issued, fp,
                docNumber + " · Issued " + issued + " SAST · Fingerprint " + fp);
    }

    static boolean isSafety(String severity) { return "CRITICAL".equals(severity); }

    static String severityLabel(String s) {
        return switch (s == null ? "" : s) { case "CRITICAL" -> "SAFETY"; case "HIGH" -> "MAJOR"; default -> "MINOR"; };
    }

    static String outcomeLabel(String o) {
        return switch (o) { case "PASS" -> "PASS"; case "FAIL" -> "FAIL"; case "NOT_APPLICABLE" -> "N/A"; default -> "NOT DONE"; };
    }

    static String typeLabel(String t) {
        if (t == null) return "";
        String s = t.replace('_', '-').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static String fingerprint(String doc, int pass, int fail, int na, int defects) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest((doc + "|" + pass + "|" + fail + "|" + na + "|" + defects).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
