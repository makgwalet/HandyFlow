package za.co.handyflow.platform.pos.dto;

/**
 * @param applied       items whose POS balance was written into Supply Chain as an opening balance
 * @param alreadyDone   items opened by an earlier run (nothing written)
 * @param conflicts     items where Supply Chain already held stock; left untouched for a person to decide
 */
public record StockCopyResult(int applied, int alreadyDone, int conflicts, boolean readyToSwitch) {}
