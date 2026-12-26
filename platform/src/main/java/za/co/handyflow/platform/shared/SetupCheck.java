package za.co.handyflow.platform.shared;

import java.util.UUID;

/** Says whether a step of the company's setup checklist is done, for a step whose records belong to another package than identity. A step without one is ticked by hand. */
public interface SetupCheck {

    /** A key of identity's SetupStep, for example BRANCHES. */
    String step();

    boolean done(UUID tenantId);
}
