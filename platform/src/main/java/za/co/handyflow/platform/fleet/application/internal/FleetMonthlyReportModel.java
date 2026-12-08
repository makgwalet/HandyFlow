package za.co.handyflow.platform.fleet.application.internal;

import za.co.handyflow.platform.fleet.application.internal.FleetCostReport.Category;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * The monthly fleet report: what the fleet cost this month by type, against last month, cost per vehicle,
 * and a few plain highlights. Pure: built from two {@link FleetCostReport}s (this month and the one before).
 */
public record FleetMonthlyReportModel(
        String company, String docNumber, String monthLabel, String periodLabel,
        String totalCost, String totalChange, String changeTone, String totalKm, String costPerKm,
        int vehicleCount, List<TypeRow> types, List<VehicleRow> vehicles, boolean moreVehicles,
        List<String> highlights, String issued, String fingerprint, String footerText) {

    public record TypeRow(String label, String amount, String share, String previous, String change, String changeTone) {}

    public record VehicleRow(String registration, String vehicle, String km, String total, String costPerKm) {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    static final int MAX_VEHICLES = 25;

    public static FleetMonthlyReportModel of(String company, YearMonth month, FleetCostReport cur,
                                             FleetCostReport prev, ZonedDateTime now) {
        List<TypeRow> types = new ArrayList<>();
        for (Category c : Category.values()) {
            BigDecimal a = cur.categoryTotals().get(c);
            BigDecimal p = prev == null ? null : prev.categoryTotals().get(c);
            if (a.signum() == 0 && (p == null || p.signum() == 0)) continue;
            types.add(new TypeRow(label(c), money(a), cur.categoryShares().get(c).toPlainString() + "%",
                    p == null ? "—" : money(p), change(a, p), tone(a, p)));
        }

        List<FleetCostReport.Row> rows = cur.rows();
        List<VehicleRow> vehicles = rows.stream().limit(MAX_VEHICLES).map(r -> new VehicleRow(r.registration(),
                join(r.make(), r.model()), r.km() + " km", money(r.total()),
                r.costPerKm() == null ? "—" : money(r.costPerKm()))).toList();

        List<String> highlights = new ArrayList<>();
        if (cur.fleetTotal().signum() == 0) {
            highlights.add("No cost was recorded for this month.");
        } else {
            Category top = null;
            for (Category c : Category.values()) {
                if (top == null || cur.categoryTotals().get(c).compareTo(cur.categoryTotals().get(top)) > 0) top = c;
            }
            highlights.add(label(top) + " was the biggest cost: " + money(cur.categoryTotals().get(top))
                    + " (" + cur.categoryShares().get(top).toPlainString() + "% of the total).");
            rows.stream().filter(r -> r.costPerKm() != null).findFirst().ifPresent(r ->
                    highlights.add(r.registration() + " cost the most per km: " + money(r.costPerKm()) + " over " + r.km() + " km."));
            long noKm = rows.stream().filter(r -> r.km() == 0 && r.total().signum() > 0).count();
            if (noKm > 0) highlights.add(noKm + (noKm == 1 ? " vehicle has" : " vehicles have")
                    + " cost but no trips logged, so no cost per km.");
            if (prev != null && prev.fleetTotal().signum() > 0) {
                highlights.add("Total cost is " + change(cur.fleetTotal(), prev.fleetTotal()).replace("+", "up ").replace("−", "down ")
                        + " on " + month.minusMonths(1).format(MONTH) + ".");
            }
        }

        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        String doc = "FR-" + month;
        String fp = fingerprint(doc, cur.fleetTotal(), cur.fleetKm(), rows.size());
        String period = cur.from().format(DAY) + " to " + cur.to().format(DAY);
        return new FleetMonthlyReportModel(company, doc, month.format(MONTH), period, money(cur.fleetTotal()),
                prev == null ? "—" : change(cur.fleetTotal(), prev.fleetTotal()),
                prev == null ? "none" : tone(cur.fleetTotal(), prev.fleetTotal()),
                cur.fleetKm() + " km", cur.fleetCostPerKm() == null ? "—" : money(cur.fleetCostPerKm()),
                rows.size(), types, vehicles, rows.size() > MAX_VEHICLES, highlights, issued, fp,
                doc + " · Issued " + issued + " SAST · Fingerprint " + fp);
    }

    static String label(Category c) {
        return switch (c) {
            case SERVICE -> "Service and workshop";
            case FUEL -> "Fuel";
            case TYRES -> "Tyres";
            case BATTERIES -> "Batteries";
            case INSURANCE -> "Insurance";
            case ACCIDENT -> "Accident repairs";
        };
    }

    /** "+12.5%" or "−3.0%"; "—" when there is nothing to compare with. */
    static String change(BigDecimal now, BigDecimal before) {
        if (before == null || before.signum() == 0) return "—";
        BigDecimal pct = now.subtract(before).multiply(BigDecimal.valueOf(100)).divide(before, 1, RoundingMode.HALF_UP);
        return (pct.signum() > 0 ? "+" : pct.signum() < 0 ? "−" : "") + pct.abs().toPlainString() + "%";
    }

    /** Cost going up is bad, going down is good. */
    static String tone(BigDecimal now, BigDecimal before) {
        if (before == null || before.signum() == 0) return "none";
        int c = now.compareTo(before);
        return c > 0 ? "bad" : c < 0 ? "good" : "none";
    }

    static String money(BigDecimal v) {
        return "R " + String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP)).replace(',', ' ');
    }

    private static String join(String a, String b) { return ((a == null ? "" : a) + " " + (b == null ? "" : b)).trim(); }

    private static String fingerprint(String doc, BigDecimal total, int km, int vehicles) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest((doc + "|" + total.toPlainString() + "|" + km + "|" + vehicles).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
