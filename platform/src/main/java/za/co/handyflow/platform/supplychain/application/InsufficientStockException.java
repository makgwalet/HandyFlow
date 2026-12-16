package za.co.handyflow.platform.supplychain.application;

import za.co.handyflow.platform.shared.BusinessException;

import java.util.List;

/** Thrown by {@link StockFacade#issueForSale} before anything is written. */
public class InsufficientStockException extends BusinessException {

    private final transient List<StockFacade.Shortage> shortages;

    public InsufficientStockException(List<StockFacade.Shortage> shortages) {
        super("Insufficient stock for " + shortages.size() + " item" + (shortages.size() == 1 ? "" : "s"));
        this.shortages = List.copyOf(shortages);
    }

    public List<StockFacade.Shortage> getShortages() { return shortages; }
}
