package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Everything the workshop job card shows, already worked out and formatted. Totals are sums of the cost lines;
 * VAT is 15% of the subtotal; the variance compares the subtotal with the quote (the quote is entered excluding VAT).
 */
public record JobCardModel(
        String company, String docNumber, String workOrderRef, String status, String issued, String fingerprint, String footerText,
        String priority, String type, String date, String requiredBy,
        String registration, String vehicle, String vin, String odometerIn, String engineHours,
        String workshop, String technician, String started, String completed, String quoteRef,
        String title, String description, String completion,
        List<Section> sections, String labour, String parts, String sublet,
        String subtotal, String vat, String total,
        String quoted, String variance, boolean overQuote, String approved, String approvalNote) {

    public record Row(String description, String partNo, String technician, String qty, String unit, String rate, String amount) {}

    /** Which document this is: the job card, or the purchase order sent to the supplier. */
    public record Kind(boolean purchaseOrder, String heading, String supplier) {}

    public record Section(String title, List<Row> rows) {}

    /** One cost line in plain form. {@code type} is LABOUR, PART, SUBLET or OTHER. */
    public record Line(String type, String description, String partNo, String technician, BigDecimal qty, BigDecimal unitCost) {
        BigDecimal total() { return qty.multiply(unitCost).setScale(2, RoundingMode.HALF_UP); }
    }

    /** The facts the template needs, as plain values. Missing values are null. */
    public record Input(
            String company, String reference, String workOrderRef, String status, String priority, String type,
            java.time.LocalDate date, java.time.LocalDate requiredBy,
            String registration, String vehicle, String vin, Integer odometerIn, BigDecimal engineHours,
            String workshop, String technician, java.time.Instant started, java.time.Instant completed, String quoteRef,
            String title, String description, String completionNotes,
            List<Line> lines, BigDecimal quoted, java.time.Instant approvedAt, String approvalNote) {}

    static final BigDecimal VAT_RATE = new BigDecimal("0.15");
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);

    public static JobCardModel of(Input in, ZonedDateTime now) {
        BigDecimal labour = sum(in.lines(), "LABOUR");
        BigDecimal parts = sum(in.lines(), "PART");
        BigDecimal other = sum(in.lines(), "SUBLET").add(sum(in.lines(), "OTHER"));
        BigDecimal subtotal = labour.add(parts).add(other);
        BigDecimal vat = subtotal.multiply(VAT_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(vat);

        List<Section> sections = new ArrayList<>();
        addSection(sections, "Labour", in.lines(), "LABOUR");
        addSection(sections, "Parts", in.lines(), "PART");
        List<Row> rest = new ArrayList<>();
        for (Line l : in.lines()) if (l.type().equals("SUBLET") || l.type().equals("OTHER")) rest.add(row(l));
        if (!rest.isEmpty()) sections.add(new Section("Sublet and other", rest));

        String quoted = in.quoted() == null ? "No quote recorded" : money(in.quoted()) + " excl. VAT"
                + (in.quoteRef() == null || in.quoteRef().isBlank() ? "" : " · " + in.quoteRef());
        String variance = "";
        boolean over = false;
        if (in.quoted() != null && in.quoted().signum() > 0) {
            BigDecimal diff = subtotal.subtract(in.quoted());
            BigDecimal pct = diff.multiply(BigDecimal.valueOf(100)).divide(in.quoted(), 1, RoundingMode.HALF_UP);
            over = diff.signum() > 0;
            variance = (diff.signum() < 0 ? "−" : diff.signum() > 0 ? "+" : "") + money(diff.abs())
                    + " (" + (diff.signum() < 0 ? "−" : diff.signum() > 0 ? "+" : "") + pct.abs() + "%)";
        }

        String issued = now.withZoneSameInstant(SAST).format(STAMP);
        String fp = fingerprint(in.reference(), subtotal, in.lines().size(), in.status());
        return new JobCardModel(in.company(), in.reference(), nz(in.workOrderRef()), in.status(), issued, fp,
                in.reference() + " · Issued " + issued + " SAST · Fingerprint " + fp,
                nz(in.priority()), nz(in.type()), in.date() == null ? "" : in.date().format(DAY),
                in.requiredBy() == null ? "—" : in.requiredBy().format(DAY),
                nz(in.registration()), nz(in.vehicle()), nz(in.vin()),
                in.odometerIn() == null ? "—" : String.format(Locale.ENGLISH, "%,d km", in.odometerIn()).replace(',', ' '),
                in.engineHours() == null ? "—" : in.engineHours().stripTrailingZeros().toPlainString() + " h",
                in.workshop() == null ? "In-house workshop" : in.workshop(), in.technician() == null ? "Not assigned" : in.technician(),
                in.started() == null ? "—" : in.started().atZone(SAST).format(STAMP),
                in.completed() == null ? "—" : in.completed().atZone(SAST).format(STAMP),
                in.quoteRef() == null ? "—" : in.quoteRef(),
                nz(in.title()), nz(in.description()), nz(in.completionNotes()),
                sections, money(labour), money(parts), money(other), money(subtotal), money(vat), money(total),
                quoted, variance, over,
                in.approvedAt() == null ? "Not approved" : in.approvedAt().atZone(SAST).format(STAMP), nz(in.approvalNote()));
    }

    private static void addSection(List<Section> out, String title, List<Line> lines, String type) {
        List<Row> rows = lines.stream().filter(l -> l.type().equals(type)).map(JobCardModel::row).toList();
        if (!rows.isEmpty()) out.add(new Section(title, rows));
    }

    private static Row row(Line l) {
        String unit = switch (l.type()) { case "LABOUR" -> "h"; case "PART" -> "ea"; default -> "ea"; };
        return new Row(l.description(), nz(l.partNo()).isEmpty() ? nz(l.technician()) : l.partNo(),
                l.partNo() == null || l.partNo().isBlank() ? "" : nz(l.technician()),
                l.qty().stripTrailingZeros().toPlainString(), unit, money(l.unitCost()), money(l.total()));
    }

    private static BigDecimal sum(List<Line> lines, String type) {
        return lines.stream().filter(l -> l.type().equals(type)).map(Line::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** R 14 900.00 style. */
    static String money(BigDecimal v) {
        return "R " + String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP)).replace(',', ' ');
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static String fingerprint(String ref, BigDecimal subtotal, int lines, String status) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest((ref + "|" + subtotal + "|" + lines + "|" + status).getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(h).substring(0, 12).toUpperCase(Locale.ROOT);
            return hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
