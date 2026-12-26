package za.co.handyflow.platform.billing.dto;

import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;

import java.time.Instant;
import java.util.List;

/**
 * What the signed-in person's company may open now. The web uses it to choose a page; the server checks every request again.
 *
 * @param state         where the account stands under the 7 + 30 day rules, also while those rules are only reported
 * @param stateUntil    when that state ends by itself, or null
 * @param accountAccess what the account may do today, with the switches as they are now
 * @param stagesOn      false while the read-only and restricted stages are only reported
 * @param permissions   the permissions in this person's token
 * @param version       changes when the company's access changes in a way that makes old tokens stale
 */
public record MyAccessResponse(EntitlementState state, Instant stateUntil, EntitlementState.Access accountAccess, boolean stagesOn,
                               List<ModuleAccess> modules, List<String> permissions, long version) {

    /**
     * @param open     false when opening the module would be refused today. True for a module that is only reported
     * @param readOnly true when changes would be refused today but viewing is allowed
     * @param source   why the company has it, or null when it does not
     */
    public record ModuleAccess(String key, boolean open, boolean readOnly, EntitlementSnapshot.Source source, String tier, Instant until) {}
}
