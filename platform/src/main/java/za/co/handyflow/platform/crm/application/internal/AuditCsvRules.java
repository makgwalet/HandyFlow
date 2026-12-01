package za.co.handyflow.platform.crm.application.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;

/** What the audit log export looks like. Pure, no database. */
public final class AuditCsvRules {
    public static final int MAX_ROWS = 20_000;
    public static final int PAGE = 500;
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    static final String[] HEADER = {"When", "Who", "What", "Record", "Action", "Detail"};

    private AuditCsvRules() {}

    public record Row(Instant when, String who, AuditEntity entity, String record, AuditAction action, String detail) {}

    public static String header() { return CsvRules.row(HEADER); }

    public static String line(Row r) {
        return CsvRules.row(new String[]{
                r.when() == null ? "" : WHEN.format(ZonedDateTime.ofInstant(r.when(), ZONE)),
                r.who() == null || r.who().isBlank() ? "System" : r.who(),
                r.entity() == null ? "" : label(r.entity().name()),
                r.record(), r.action() == null ? "" : label(r.action().name()), r.detail()});
    }

    /** CUSTOM_FIELD becomes "Custom field". */
    static String label(String enumName) {
        String s = enumName.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String filename(LocalDate from, LocalDate to, LocalDate today) {
        if (from == null && to == null) return "crm-audit-" + today + ".csv";
        return "crm-audit-" + (from == null ? "start" : from.toString()) + "-to-" + (to == null ? today.toString() : to.toString()) + ".csv";
    }

    public static String tooMany() {
        return "More than " + MAX_ROWS + " lines match. Choose a shorter date range and export again.";
    }
}
