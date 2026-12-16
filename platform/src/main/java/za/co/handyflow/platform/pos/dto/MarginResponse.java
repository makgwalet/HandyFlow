package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Margin per item for a date range (phase 2E). Revenue is ex-VAT, sales less returns. Margin is worked out only on lines
 * whose cost was known when they were sold; "unknownCostRevenue" is the revenue left out of it, never guessed.
 * marginPct is null when no revenue has a known cost.
 */
public record MarginResponse(LocalDate from, LocalDate to, String timeZone, List<Line> items, Line totals) {
    public record Line(String key, String label, BigDecimal qty, BigDecimal revenue, BigDecimal unknownCostRevenue,
                       BigDecimal cost, BigDecimal margin, BigDecimal marginPct) {}
}
