package za.co.handyflow.platform.crm.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import za.co.handyflow.platform.crm.domain.model.LostReason;
import za.co.handyflow.platform.crm.domain.model.OpportunityStage;

/** What the opportunity export looks like. Pure, no database: the service gathers the rows, this writes them. */
public final class OpportunityCsvRules {
    /** More than this and the export is refused rather than cut short without saying so. */
    public static final int MAX_ROWS = 50_000;
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;

    static final String[] HEADER = {"Opportunity", "Company", "Stage", "Amount", "Weighted value", "Expected close", "Owner",
            "Lost reason", "Lost note", "Created", "Closed"};

    private OpportunityCsvRules() {}

    public record Row(String name, String company, OpportunityStage stage, BigDecimal amount, BigDecimal weighted, LocalDate expectedClose,
                      String owner, LostReason lostReason, String lostNote, Instant createdAt, Instant closedAt) {}

    public static String header() { return CsvRules.row(HEADER); }

    public static String line(Row r) {
        return CsvRules.row(new String[]{
                r.name(), r.company(), r.stage() == null ? "" : label(r.stage().name()),
                money(r.amount()), money(r.weighted()), r.expectedClose() == null ? "" : DAY.format(r.expectedClose()),
                r.owner(), r.lostReason() == null ? "" : label(r.lostReason().name()), r.lostNote(),
                day(r.createdAt()), day(r.closedAt())});
    }

    static String money(BigDecimal v) { return v == null ? "" : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }

    static String day(Instant i) { return i == null ? "" : DAY.format(ZonedDateTime.ofInstant(i, ZONE)); }

    /** PROPOSAL becomes "Proposal"; NOT_A_FIT becomes "Not a fit". */
    static String label(String enumName) {
        String s = enumName.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String filename(boolean openOnly, LocalDate today) {
        return (openOnly ? "opportunities-open-" : "opportunities-") + today + ".csv";
    }

    public static String tooMany(int count) {
        return "There are " + count + " opportunities, more than the " + MAX_ROWS + " one export can hold. Export the open ones only.";
    }
}
