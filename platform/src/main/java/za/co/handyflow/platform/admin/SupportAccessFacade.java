package za.co.handyflow.platform.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What a customer may know about HandyFlow staff who looked at its data. The privacy page of the company reads this. */
public interface SupportAccessFacade {

    /** @param emergency two staff agreed without asking the company first
     *  @param ended     when it was over, or null while it is open */
    record Visit(UUID id, boolean emergency, String staff, String approvedBy, String ticket, String reason, List<String> modules, List<String> shows, Instant from, Instant until, Instant ended, boolean open,
                 Instant told, String review, List<Look> looks) {}

    /** @param refused why it stayed closed, or null when it was shown */
    record Look(String module, String path, int times, Instant first, Instant last, String refused) {}

    /** Every session that was ever open in this company, the newest first.
     *  @param before only sessions that began earlier, to read on; null for the newest */
    List<Visit> visits(UUID tenantId, Instant before, int limit);

    /** The company ends it. False when it was over already, or is not in this company. */
    boolean endFor(UUID tenantId, UUID session, String by);
}
