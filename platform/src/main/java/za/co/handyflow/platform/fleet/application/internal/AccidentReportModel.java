package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Everything the accident report and claim pack shows, formatted. Text a person typed (description, witnesses) is
 * passed through as is; the template escapes it. A licence number is shown only by its last four characters.
 */
public record AccidentReportModel(
        String company, String docNumber, String status, String statusTone, String summary,
        String date, String time, String location, String registration, String driver, String claimNumber,
        String weather, String road, String drivable, String injuries, String fatalities,
        String vehicle, String insurer,
        String driverName, String licence, String licenceNumber,
        String description,
        boolean hasOtherParty, String otherReg, String otherDriver, String otherContact, String otherInsurer, String otherDamage,
        String policeStation, String policeCase, String policeRef,
        String witnesses,
        String estimatedDamage, String repairer, String repairCost, String returnedToService, List<String> workOrders,
        String claimStatus, String claimInsurer, String claimRef, String excess, String assessor, String assessmentDate,
        String submitted, String settlement, String settledOn,
        String resolution,
        List<EvidenceRow> evidence, List<PhotoView> photos, String issued, String fingerprint, String footerText) {

    public record EvidenceRow(String type, String fileName, String description) {}

    public record PhotoView(String caption, String dataUri) {}

    public List<List<PhotoView>> photoRows() {
        List<List<PhotoView>> rows = new java.util.ArrayList<>();
        for (int i = 0; i < photos.size(); i += 3) rows.add(photos.subList(i, Math.min(i + 3, photos.size())));
        return rows;
    }

    /** The plain facts; missing values are null. Enum fields are passed as their names. */
    public record Input(
            String company, String reference, String status, Instant occurredAt, String location,
            String registration, String vehicle, String driverName, String licenceCode, LocalDate licenceExpiry, String licenceNumber,
            String weather, String road, boolean drivable, int injuries, int fatalities,
            String description, String witnesses,
            String otherReg, String otherDriver, String otherContact, String otherInsurer, BigDecimal thirdPartyDamage,
            String policeStation, String policeCase, String policeRef,
            BigDecimal estimatedDamage, String repairer, BigDecimal repairCost, LocalDate returnedToService, List<String> workOrders,
            String claimStatus, String claimInsurer, String claimNumber, BigDecimal excess, String assessor, LocalDate assessmentDate,
            LocalDate submitted, BigDecimal settlement, LocalDate settledOn, String resolution,
            List<EvidenceRow> evidence, List<PhotoView> photos) {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

    public static AccidentReportModel of(Input in, ZonedDateTime now) {
        ZonedDateTime at = in.occurredAt() == null ? null : in.occurredAt().atZone(SAST);
        boolean other = notBlank(in.otherReg()) || notBlank(in.otherDriver()) || notBlank(in.otherContact())
                || notBlank(in.otherInsurer()) || in.thirdPartyDamage() != null;
        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        String fp = fingerprint(in.reference(), in.status(), in.injuries(), in.fatalities(), in.estimatedDamage(), in.claimStatus());
        String summary = (in.fatalities() > 0 ? in.fatalities() + " fatal · " : "")
                + (in.injuries() > 0 ? in.injuries() + " injured · " : "")
                + (in.drivable() ? "vehicle drivable" : "vehicle not drivable");
        return new AccidentReportModel(in.company(), in.reference(), statusLabel(in.status()), tone(in.status()), summary,
                at == null ? "—" : at.format(DAY), at == null ? "—" : at.format(HOUR), nz(in.location(), "—"),
                nz(in.registration(), "—"), nz(in.driverName(), "—"), nz(in.claimNumber(), "—"),
                words(in.weather()), words(in.road()), in.drivable() ? "Yes" : "No",
                String.valueOf(in.injuries()), String.valueOf(in.fatalities()),
                nz(in.vehicle(), "—"), nz(in.claimInsurer(), "—"),
                nz(in.driverName(), "—"),
                in.licenceCode() == null ? "—" : "Code " + in.licenceCode() + (in.licenceExpiry() == null ? "" : " · valid to " + in.licenceExpiry().format(DAY)),
                mask(in.licenceNumber()),
                nz(in.description(), ""),
                other, nz(in.otherReg(), "—"), nz(in.otherDriver(), "—"), nz(in.otherContact(), "—"), nz(in.otherInsurer(), "—"),
                money(in.thirdPartyDamage()),
                nz(in.policeStation(), "—"), nz(in.policeCase(), "—"), nz(in.policeRef(), "—"),
                nz(in.witnesses(), ""),
                money(in.estimatedDamage()), nz(in.repairer(), "—"), money(in.repairCost()),
                in.returnedToService() == null ? "—" : in.returnedToService().format(DAY),
                in.workOrders() == null ? List.of() : in.workOrders(),
                claimLabel(in.claimStatus()), nz(in.claimInsurer(), "—"), nz(in.claimNumber(), "—"), money(in.excess()),
                nz(in.assessor(), "—"), in.assessmentDate() == null ? "—" : in.assessmentDate().format(DAY),
                in.submitted() == null ? "—" : in.submitted().format(DAY), money(in.settlement()),
                in.settledOn() == null ? "—" : in.settledOn().format(DAY),
                nz(in.resolution(), ""),
                in.evidence(), in.photos(), issued, fp, in.reference() + " · Issued " + issued + " SAST · Fingerprint " + fp);
    }

    static String statusLabel(String s) {
        return switch (s == null ? "" : s) {
            case "REPORTED" -> "REPORTED";
            case "UNDER_ASSESSMENT" -> "UNDER ASSESSMENT";
            case "IN_REPAIR" -> "IN REPAIR";
            case "CLOSED" -> "CLOSED";
            case "WRITTEN_OFF" -> "WRITTEN OFF";
            default -> nz(s, "");
        };
    }

    static String tone(String s) {
        return switch (s == null ? "" : s) { case "CLOSED" -> "good"; case "WRITTEN_OFF" -> "bad"; default -> "warn"; };
    }

    static String claimLabel(String s) {
        return switch (s == null ? "" : s) {
            case "NOT_CLAIMED" -> "Not claimed";
            case "SUBMITTED" -> "Submitted";
            case "ASSESSING" -> "Under assessment";
            case "APPROVED" -> "Approved";
            case "REJECTED" -> "Rejected";
            case "SETTLED" -> "Settled";
            default -> "—";
        };
    }

    /** Last four characters only: 4021 0003 8817 becomes •••• 8817. */
    static String mask(String number) {
        if (number == null || number.isBlank()) return "—";
        String t = number.replaceAll("\\s", "");
        return t.length() <= 4 ? "••••" : "•••• " + t.substring(t.length() - 4);
    }

    static String money(BigDecimal v) {
        return v == null ? "—" : "R " + String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP)).replace(',', ' ');
    }

    private static String words(String enumName) {
        if (enumName == null || enumName.isBlank()) return "—";
        String s = enumName.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    private static String nz(String s, String fallback) { return s == null || s.isBlank() ? fallback : s; }

    private static String fingerprint(String ref, String status, int inj, int fat, BigDecimal dmg, String claim) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest((ref + "|" + status + "|" + inj + "|" + fat + "|" + dmg + "|" + claim).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
