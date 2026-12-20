package za.co.handyflow.platform.pos.dto;

import java.time.Instant;
import java.util.List;

/** POS-2: the setup checklist and the settings history. */
public final class PosSetupDtos {
    private PosSetupDtos() {}

    public record ChecklistItem(String key, String label, boolean ok, boolean blocking, String detail) {}

    /** {@code confirmed}: a first sale is allowed. {@code canConfirm}: every blocking item is right. */
    public record Checklist(boolean confirmed, boolean canConfirm, List<ChecklistItem> items) {}

    public record SettingChange(Instant changedAt, String changedByName, String setting, String oldValue, String newValue, String source) {}
}
