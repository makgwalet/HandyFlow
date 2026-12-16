package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * What stands between a tenant and selling from Supply Chain stock. Read only; building it changes nothing.
 *
 * @param stockSource     POS or SUPPLYCHAIN (where sales take stock from right now)
 * @param readyToSwitch   true when there is no blocking finding
 */
public record StockCutoverReport(String stockSource, boolean readyToSwitch, List<Finding> findings, List<Row> rows) {

    /** @param blocking a blocking finding must be cleared before copying or switching, as the code says */
    public record Finding(String code, boolean blocking, String message, int count) {}

    /** One stock item: POS quantity, Supply Chain quantity (null when it has no record there) and the difference. */
    public record Row(UUID catalogueItemId, String itemName, BigDecimal posQty, BigDecimal supplyChainQty, BigDecimal difference) {}
}
