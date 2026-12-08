package za.co.handyflow.platform.fleet.domain.model;

import java.util.EnumSet;
import java.util.Set;

/** What the company has done about a fine. PAID and CANCELLED are final. */
public enum FineStatus {
    OPEN, REPRESENTATION, NOMINATED, PAID, CANCELLED;

    public Set<FineStatus> next() {
        return switch (this) {
            case OPEN -> EnumSet.of(REPRESENTATION, NOMINATED, PAID, CANCELLED);
            case REPRESENTATION -> EnumSet.of(OPEN, NOMINATED, PAID, CANCELLED);
            case NOMINATED -> EnumSet.of(OPEN, CANCELLED);   // OPEN: the nomination was rejected and the fine comes back to us
            case PAID, CANCELLED -> EnumSet.noneOf(FineStatus.class);
        };
    }

    public boolean canMoveTo(FineStatus target) { return next().contains(target); }

    /** True while the company still has something to do about it. */
    public boolean isLive() { return this == OPEN || this == REPRESENTATION; }
}
