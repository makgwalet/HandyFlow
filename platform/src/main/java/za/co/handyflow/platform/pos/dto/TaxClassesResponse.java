package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * T6: takings split by tax class, sales less refunds, from the lines. {@code transactionVat} and {@code transactionTotal} are the
 * same period taken from the sales themselves; the {@code vatDifference} and {@code totalDifference} are what the lines do not
 * show (a sale-level discount is on the sale, not on its lines). Nothing here is a VAT return.
 */
public record TaxClassesResponse(LocalDate from, LocalDate to, String timeZone, List<Line> lines, Line total,
                                 BigDecimal transactionVat, BigDecimal transactionTotal,
                                 BigDecimal vatDifference, BigDecimal totalDifference, List<String> notes) {

    public record Line(String taxClass, String label, BigDecimal net, BigDecimal vat, BigDecimal gross) {}
}
