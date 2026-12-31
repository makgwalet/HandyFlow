package za.co.handyflow.platform.approvals.application;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * A module that decides itself who may approve its documents, asked at the moment somebody approves. The general rules ("not whoever prepared it", "not whoever gave the step before")
 * are fixed when a request starts and never give way, so a company with one or two people could not finish a request with two steps. For a document type that has a rule here, the rule
 * replaces both. It is asked on every route: the module's own screen and the Approvals inbox.
 * <p>One module has such a rule: Accounts Payable, for bills.
 */
public interface ApproverRule {

    boolean covers(String module, String entityType);

    /**
     * Throws when this person may not approve.
     *
     * @param permission the permission this step asks for; null when the step names a person
     * @param earlier    who approved the earlier steps of this request, in order
     */
    void requireMayApprove(TenantId tenantId, UUID entityId, UUID actor, String permission, List<UUID> earlier);
}
