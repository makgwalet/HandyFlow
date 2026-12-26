package za.co.handyflow.platform.identity;

import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/** For HR: a person who leaves the company loses the sign-in to it, and only to it. */
public interface MembershipFacade {

    /** ENDED: at once. WILL_END: after the last day. ONLY_OWNER: nothing was done, because the company would be left without an Owner. NOT_A_MEMBER: no active sign-in. */
    enum Outcome { ENDED, WILL_END, ONLY_OWNER, NOT_A_MEMBER }

    /** @param lastDay the last day worked; access ends when it is over, South African time */
    Outcome employmentEnds(TenantId tenant, UUID membershipId, LocalDate lastDay, UUID by);
}
