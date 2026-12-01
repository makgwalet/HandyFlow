package za.co.handyflow.platform.crm.application.internal;

import java.time.LocalDate;
import java.util.Locale;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;

/** What the segment export looks like. Pure, no database. */
public final class SegmentCsvRules {
    public static final int MAX_ROWS = 50_000;
    static final String[] HEADER = {"Name", "Email", "Phone", "Type", "Status"};

    private SegmentCsvRules() {}

    public record Row(String name, String email, String phone, CustomerType type, CustomerStatus status) {}

    public static String header() { return CsvRules.row(HEADER); }

    public static String line(Row r) {
        return CsvRules.row(new String[]{r.name(), r.email(), r.phone(),
                r.type() == null ? "" : label(r.type().name()), r.status() == null ? "" : label(r.status().name())});
    }

    static String label(String enumName) {
        String s = enumName.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** "Gauteng VIPs (2026)" becomes "segment-gauteng-vips-2026-2026-11-30.csv": letters and digits only, at most 40 characters of name. */
    public static String filename(String segmentName, LocalDate today) {
        String slug = segmentName == null ? "" : segmentName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > 40) slug = slug.substring(0, 40).replaceAll("-+$", "");
        return "segment-" + (slug.isEmpty() ? "export" : slug) + "-" + today + ".csv";
    }

    public static String tooMany(int count) {
        return "This segment has " + count + " customers, more than the " + MAX_ROWS + " one export can hold.";
    }
}
