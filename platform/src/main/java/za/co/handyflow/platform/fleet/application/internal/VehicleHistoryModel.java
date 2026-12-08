package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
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

/**
 * The vehicle history report: identity, ownership, service history, accidents, odometer corrections,
 * lifecycle events and lifetime running cost. Pure; the service maps entities into {@link Input}.
 */
public record VehicleHistoryModel(
        String company, String docNumber, String registration, String title, List<Field> identity, List<Field> ownership,
        List<Field> summary, List<ServiceRow> services, int serviceCount, List<AccidentRow> accidents, int accidentCount,
        List<CorrectionRow> corrections, List<EventRow> events, List<Field> costs, String costNote,
        boolean hasServices, boolean hasAccidents, boolean hasCorrections, boolean hasEvents,
        String issued, String fingerprint, String footerText) {

    public record Field(String label, String value) {}
    public record ServiceRow(String date, String type, String description, String odometer, String supplier, String cost) {}
    public record AccidentRow(String date, String reference, String location, String status, String repairCost) {}
    public record CorrectionRow(String date, String from, String to, String reason) {}
    public record EventRow(String date, String type, String change, String note) {}

    // ── input ────────────────────────────────────────────────────────────────
    public record ServiceIn(LocalDate date, String type, String description, Integer odometer, String supplier, BigDecimal cost) {}
    public record AccidentIn(LocalDate date, String reference, String location, String status, BigDecimal repairCost) {}
    public record CorrectionIn(LocalDate date, int from, int to, String reason) {}
    public record EventIn(LocalDate date, String type, String from, String to, String note) {}

    public record Input(
            String registration, String make, String model, Integer year, String colour, String vin, String engineNumber,
            String vehicleType, String fuelType, String status, String lifecycleStatus, int odometer,
            String acquisition, LocalDate purchaseDate, BigDecimal purchasePrice, BigDecimal bookValue, BigDecimal estimatedValue,
            List<ServiceIn> services, List<AccidentIn> accidents, List<CorrectionIn> corrections, List<EventIn> events,
            BigDecimal serviceCost, BigDecimal fuelCost, BigDecimal otherCost, BigDecimal totalCost, int tripKm,
            BigDecimal costPerKm) {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    static final int MAX_ROWS = 40;

    public static VehicleHistoryModel of(String company, Input in, ZonedDateTime now) {
        List<ServiceIn> services = in.services().stream()
                .sorted(Comparator.comparing(ServiceIn::date, Comparator.nullsLast(Comparator.reverseOrder()))).toList();
        List<AccidentIn> accidents = in.accidents().stream()
                .sorted(Comparator.comparing(AccidentIn::date, Comparator.nullsLast(Comparator.reverseOrder()))).toList();

        List<Field> identity = fields(
                "Registration", in.registration(),
                "Make and model", join(in.make(), in.model()),
                "Year", in.year() == null ? null : String.valueOf(in.year()),
                "Colour", in.colour(), "VIN", in.vin(), "Engine number", in.engineNumber(),
                "Vehicle type", words(in.vehicleType()), "Fuel", words(in.fuelType()));

        List<Field> ownership = fields(
                "Acquired by", words(in.acquisition()),
                "Purchase date", in.purchaseDate() == null ? null : in.purchaseDate().format(DAY),
                "Purchase price", in.purchasePrice() == null ? null : money(in.purchasePrice()),
                "Book value", in.bookValue() == null ? null : money(in.bookValue()),
                "Estimated market value", in.estimatedValue() == null ? null : money(in.estimatedValue()));

        String lastService = services.isEmpty() || services.get(0).date() == null ? null : services.get(0).date().format(DAY);
        List<Field> summary = fields(
                "Status", words(in.status()),
                "Lifecycle", words(in.lifecycleStatus()),
                "Odometer", String.format(Locale.ENGLISH, "%,d km", in.odometer()).replace(',', ' '),
                "Services recorded", String.valueOf(services.size()),
                "Last service", lastService,
                "Accidents recorded", String.valueOf(accidents.size()));

        List<Field> costs = List.of(
                new Field("Service and workshop", money(in.serviceCost())),
                new Field("Fuel", money(in.fuelCost())),
                new Field("Tyres, batteries, insurance, accident repairs", money(in.otherCost())),
                new Field("Lifetime running cost", money(in.totalCost())),
                new Field("Distance on logged trips", String.format(Locale.ENGLISH, "%,d km", in.tripKm()).replace(',', ' ')),
                new Field("Running cost per km", in.costPerKm() == null ? "—" : money(in.costPerKm())));

        List<ServiceRow> sRows = services.stream().limit(MAX_ROWS).map(s -> new ServiceRow(
                s.date() == null ? "—" : s.date().format(DAY), words(s.type()), nz(s.description()),
                s.odometer() == null ? "—" : String.format(Locale.ENGLISH, "%,d km", s.odometer()).replace(',', ' '),
                nz(s.supplier()), s.cost() == null ? "—" : money(s.cost()))).toList();
        List<AccidentRow> aRows = accidents.stream().limit(MAX_ROWS).map(a -> new AccidentRow(
                a.date() == null ? "—" : a.date().format(DAY), nz(a.reference()), nz(a.location()), words(a.status()),
                a.repairCost() == null ? "—" : money(a.repairCost()))).toList();
        List<CorrectionRow> cRows = in.corrections().stream()
                .sorted(Comparator.comparing(CorrectionIn::date, Comparator.nullsLast(Comparator.reverseOrder()))).limit(MAX_ROWS)
                .map(c -> new CorrectionRow(c.date() == null ? "—" : c.date().format(DAY),
                        km(c.from()), km(c.to()), nz(c.reason()))).toList();
        List<EventRow> eRows = in.events().stream()
                .sorted(Comparator.comparing(EventIn::date, Comparator.nullsLast(Comparator.reverseOrder()))).limit(MAX_ROWS)
                .map(e -> new EventRow(e.date() == null ? "—" : e.date().format(DAY), words(e.type()),
                        e.from() == null && e.to() == null ? "" : words(e.from()) + " → " + words(e.to()), nz(e.note()))).toList();

        ZonedDateTime n = now.withZoneSameInstant(SAST);
        String issued = n.format(STAMP);
        String doc = "VHR-" + n.getYear() + "-" + in.registration().replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        String fp = fingerprint(doc, in.totalCost(), in.odometer(), services.size(), accidents.size());
        String note = "Running cost counts service and workshop spend, fuel, tyres, batteries, insurance and accident repairs recorded in Fleet. "
                + "Purchase price and depreciation are not included. Tolls, fines and licence fees are not recorded in Fleet yet.";
        return new VehicleHistoryModel(company, doc, in.registration(), join(in.make(), in.model()), identity, ownership,
                summary, sRows, services.size(), aRows, accidents.size(), cRows, eRows, costs, note,
                !sRows.isEmpty(), !aRows.isEmpty(), !cRows.isEmpty(), !eRows.isEmpty(),
                issued, fp, doc + " · Issued " + issued + " SAST · Fingerprint " + fp);
    }

    /** Pairs of label, value; pairs with a blank value are dropped. */
    private static List<Field> fields(String... kv) {
        java.util.ArrayList<Field> out = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] != null && !kv[i + 1].isBlank()) out.add(new Field(kv[i], kv[i + 1]));
        }
        return out;
    }

    /** BUSINESS_USE → "Business use"; null → "". */
    static String words(String s) {
        if (s == null || s.isBlank()) return "";
        String t = s.replace('_', ' ').toLowerCase(Locale.ENGLISH);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String km(int v) { return String.format(Locale.ENGLISH, "%,d km", v).replace(',', ' '); }
    private static String nz(String s) { return s == null ? "" : s; }
    private static String join(String a, String b) { return ((a == null ? "" : a) + " " + (b == null ? "" : b)).trim(); }

    static String money(BigDecimal v) {
        return "R " + String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP)).replace(',', ' ');
    }

    private static String fingerprint(String doc, BigDecimal total, int odo, int services, int accidents) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(
                    (doc + "|" + total.toPlainString() + "|" + odo + "|" + services + "|" + accidents).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
