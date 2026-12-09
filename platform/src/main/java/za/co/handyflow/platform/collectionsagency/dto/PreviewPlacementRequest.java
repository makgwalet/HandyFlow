package za.co.handyflow.platform.collectionsagency.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A portfolio import to check without placing it. Lines are deliberately not validated here: the point is to report every problem. */
public record PreviewPlacementRequest(List<PreviewLine> lines, Integer statedCount, BigDecimal statedTotal) {
    public record PreviewLine(String accountReference, String debtorName, BigDecimal originalDebtAmount, String debtorEmail,
                              String debtorPhone, String debtorAddress, LocalDate originalDebtDate) {}
}
