package za.co.handyflow.platform.supplychain.application.internal;

import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Pure helper (no Spring, no database): checks requested lines and merges them, in a fixed item order. */
final class StockLines {

    private StockLines() {}

    /**
     * One line per item, quantities added together, sorted by item id. The fixed order is the lock order, so two
     * sales for the same items cannot wait on each other in opposite directions.
     */
    static List<StockFacade.Line> merge(List<StockFacade.Line> lines) {
        if (lines == null || lines.isEmpty()) throw new BusinessException("No stock lines given");
        Map<UUID, BigDecimal> sum = new TreeMap<>();
        for (StockFacade.Line l : lines) {
            if (l == null || l.catalogueItemId() == null) throw new BusinessException("A stock line has no catalogue item");
            if (l.qty() == null || l.qty().signum() <= 0) throw new BusinessException("Stock line quantity must be above zero");
            sum.merge(l.catalogueItemId(), l.qty(), BigDecimal::add);
        }
        return sum.entrySet().stream().map(e -> new StockFacade.Line(e.getKey(), e.getValue())).toList();
    }
}
