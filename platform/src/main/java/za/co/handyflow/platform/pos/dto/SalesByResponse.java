package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Sales less refunds per till or per cashier for a date range (phase 2A). Totals are VAT-inclusive; days are counted in South African time. */
public record SalesByResponse(String groupBy, LocalDate from, LocalDate to, String timeZone,
                              List<Line> groups, Line totals) {
    public record Line(String key, String label, long salesCount, BigDecimal salesTotal,
                       long refundCount, BigDecimal refundTotal, BigDecimal netTotal, BigDecimal netVat) {}
}
