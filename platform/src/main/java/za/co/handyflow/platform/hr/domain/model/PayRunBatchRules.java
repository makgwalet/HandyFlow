package za.co.handyflow.platform.hr.domain.model;

/**
 * How many database writes a pay run may group together. Zero (the default) means none are grouped and a run saves exactly as it always has.
 * The size is kept small and whole; a negative or silly figure is treated as off, never as an error that stops payroll. Pure.
 */
public final class PayRunBatchRules {

    private PayRunBatchRules() {}

    public static final int MAX = 200;

    /** The batch size to use for a configured figure: 0 (off) unless it is between 2 and {@link #MAX}; above the maximum is held at the maximum. */
    public static int effective(Integer configured) {
        if (configured == null || configured < 2) return 0;
        return Math.min(configured, MAX);
    }
}
