package za.co.handyflow.platform.fleet.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Everything the logbook template shows, already formatted. The template only places text.
 * The fingerprint is a short hash of the figures, so a printed copy can be checked against a fresh download.
 */
public record FleetLogbookModel(
        String company, String docNumber, String period, String issued, String fingerprint,
        String registration, String vehicle, String vin, String driverLabel, boolean wholeVehicle,
        String opening, String closing, String total, String business, String privateUse, String unlogged,
        String percent, int tripCount, boolean hasUnlogged, String overlapWarning,
        List<Row> rows, String footerText) {

    public record Row(String date, String driver, String type, String route, String open, String close,
               String business, String privateKm, boolean notLogged) {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.ENGLISH);
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    static FleetLogbookModel of(LogbookSummary s, String company, String registration, String vehicle, String vin,
                                String driverName, LocalDate from, LocalDate to, ZonedDateTime now) {
        String docNumber = "LOG-" + to.getYear() + "-" + registration.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT)
                + (s.wholeVehicle() ? "" : "-D");
        String driverLabel = s.wholeVehicle() ? "All drivers of this vehicle" : (driverName == null ? "Selected driver" : driverName);
        List<Row> rows = s.lines().stream().map(l -> new Row(
                l.when().atZone(SAST).toLocalDate().format(DATE),
                l.driver() == null ? "" : l.driver(),
                typeLabel(l.type()),
                l.route() == null ? "" : l.route(),
                km(l.open()), l.close() == null ? "" : km(l.close()),
                l.businessKm() > 0 ? km(l.businessKm()) : "",
                l.privateKm() > 0 ? km(l.privateKm()) : "",
                l.notLogged())).toList();

        String fp = fingerprint(docNumber, s);
        String warning = s.overlapCount() > 0
                ? s.overlapCount() + " trip(s) start before the previous trip ended. Check the odometer readings on those trips."
                : null;
        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        return new FleetLogbookModel(company, docNumber, from.format(DATE) + " to " + to.format(DATE), issued, fp,
                registration, vehicle, vin == null ? "" : vin, driverLabel, s.wholeVehicle(),
                s.openingOdometer() == null ? "—" : km(s.openingOdometer()),
                s.closingOdometer() == null ? "—" : km(s.closingOdometer()),
                km(s.totalKm()), km(s.businessKm()), km(s.privateKm()), km(s.unloggedKm()),
                String.format(Locale.ENGLISH, "%.1f%%", s.businessPercent()), s.tripCount(),
                s.unloggedKm() > 0, warning, rows,
                docNumber + " · Issued " + issued + " · Fingerprint " + fp);
    }

    static String km(int v) { return String.format(Locale.ENGLISH, "%,d km", v).replace(',', ' '); }

    static String typeLabel(String t) {
        return switch (t == null ? "" : t) {
            case "BUSINESS" -> "Business";
            case "PRIVATE" -> "Private";
            case "COMMUTE" -> "Commute (private)";
            case "NOT_LOGGED" -> "Not logged";
            default -> t == null ? "" : t;
        };
    }

    static String fingerprint(String docNumber, LogbookSummary s) {
        String basis = docNumber + "|" + s.openingOdometer() + "|" + s.closingOdometer() + "|" + s.businessKm() + "|"
                + s.privateKm() + "|" + s.unloggedKm() + "|" + s.tripCount();
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(basis.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
