package za.co.handyflow.platform.shared;

import java.util.Set;
import java.util.UUID;

/**
 * A seam for tier limits that are decided by one module but apply where another module adds something (a person, a legal entity). The module that owns the tier
 * implements it; modules that add things call it before adding. Refuses (HandyFlowException) only when the business's enforcement is switched on; never touches
 * anything that already exists. Callers treat a missing implementation as "no limit".
 */
public interface TierLimitGate {
    /** Before inviting a person into a role. Counts only when the role gives access to the tiered module. */
    void requireRoomForInvitation(TenantId tenant, UUID roleId);

    /** Before creating a legal entity. */
    void requireRoomForLegalEntity(TenantId tenant);

    /** Before giving an existing person a role. Counts only when the role gives access to the tiered module and the person does not already have it. */
    void requireRoomForRoleChange(TenantId tenant, UUID userId, UUID newRoleId);

    /** Before adding permissions to a role. Counts the active people in the role who would gain access to the tiered module. */
    void requireRoomForRolePermissions(TenantId tenant, UUID roleId, Set<String> addedPermissionNames);
}
