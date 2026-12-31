package za.co.handyflow.platform.shared;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/**
 * How much of a module a company uses, in the unit that the module is priced by. The module supplies it as a Spring bean, because only the module knows its own
 * tables and what makes a client active; billing never looks into them. Counted once a month, just after the month has ended, and live for the Usage screen.
 * <p>
 * An implementation throws when it cannot count. It never answers zero for "I do not know": billing then makes no invoice instead of one that is too low.
 */
public interface UsageMeter {

    /** @param records what was counted, one ID for each. For seats: the users; a person without a user is counted in {@code quantity} only */
    record Count(int quantity, Set<UUID> records) {}

    /** The key in module_catalogue. */
    String moduleKey();

    /** One of them, lower case: "active client". */
    String unit();

    /** Several: "active clients". */
    String units();

    /** The unit is a person who works in the module. Whoever is counted here, and paid for, is not charged as a platform seat too. */
    boolean seats();

    /** What there is at the end of the month, or now for the running month. */
    Count count(UUID tenantId, YearMonth month);
}
