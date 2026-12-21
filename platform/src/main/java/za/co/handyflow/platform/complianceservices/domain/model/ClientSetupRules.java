package za.co.handyflow.platform.complianceservices.domain.model;

import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.SetupStep;

import java.util.List;

/** The steps to get a new client working, in the order to do them, and which are already done. Each step names the tab where it is done. */
public final class ClientSetupRules {

    private ClientSetupRules() {}

    public static List<SetupStep> steps(boolean linkedToCrm, boolean hasOwner, boolean hasObligations, boolean hasDeadlines, boolean invited) {
        return List.of(
                new SetupStep("crm", "Link the client to a customer in CRM, so it can be invoiced", linkedToCrm, "overview"),
                new SetupStep("owner", "Choose who looks after this client", hasOwner, "overview"),
                new SetupStep("obligations", "Decide which obligations apply", hasObligations, "obligations"),
                new SetupStep("deadlines", "Work out the deadlines", hasDeadlines, "deadlines"),
                new SetupStep("portal", "Invite the client to the portal", invited, "portal"));
    }

    public static int doneCount(List<SetupStep> steps) {
        int n = 0;
        for (SetupStep s : steps) if (s.done()) n++;
        return n;
    }
}
