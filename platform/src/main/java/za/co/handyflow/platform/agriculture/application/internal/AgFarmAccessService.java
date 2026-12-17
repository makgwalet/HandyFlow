package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmAccess;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmScope;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmAccessRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmScopeRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Stores and reads which farms a user may use. This patch only stores and reads; nothing calls {@link #currentScope()} to refuse a
 * request yet (enforcement is the next patch), so no user's access changes.
 */
@Service
@RequiredArgsConstructor
public class AgFarmAccessService {

    private final AgFarmScopeRepository scopes;
    private final AgFarmAccessRepository access;
    private final AgFarmRepository farms;

    /** The scope of the signed-in user. A support session has no real user and is not restricted (it is read-only anyway). */
    @Transactional(readOnly = true)
    public Scope currentScope() {
        if (TenantContext.isImpersonation() || TenantContext.getUserId() == null) return AgFarmAccessRules.UNRESTRICTED;
        return scopeOf(TenantContext.getCurrentUserId());
    }

    @Transactional(readOnly = true)
    public Scope scopeOf(UUID userId) {
        return scopeOf(TenantContext.getTenantIdAsObject(), userId);
    }

    /** For background jobs, which run without a signed-in user and name the tenant themselves. */
    @Transactional(readOnly = true)
    public Scope scopeOf(TenantId tenantId, UUID userId) {
        Boolean flag = scopes.findForUser(tenantId, userId).map(AgFarmScope::isRestricted).orElse(null);
        if (flag == null || !flag) return AgFarmAccessRules.UNRESTRICTED;
        return AgFarmAccessRules.fromStored(true, access.findFarmIdsForUser(tenantId, userId));
    }

    /**
     * Sets a user's farm access. Every farm named must be an active farm of this tenant. Turning restriction off clears the list, so
     * switching it on again later starts from an empty list rather than a forgotten one.
     */
    @Transactional
    public Scope setScope(UUID userId, boolean restricted, Collection<UUID> farmIds) {
        if (userId == null) throw new IllegalArgumentException("userId is required");
        TenantId tenantId = TenantContext.getTenantIdAsObject();
        UUID actor = TenantContext.getCurrentUserId();
        Set<UUID> wanted = restricted ? AgFarmAccessRules.normalise(farmIds) : Set.of();
        for (UUID farmId : wanted) {
            farms.findActiveById(tenantId, farmId).orElseThrow(() -> new ResourceNotFoundException("Farm", farmId.toString()));
        }
        AgFarmScope row = scopes.findForUser(tenantId, userId).orElse(null);
        if (row == null) scopes.save(AgFarmScope.create(tenantId, userId, restricted, actor));
        else { row.set(restricted, actor); scopes.save(row); }
        access.deleteForUser(tenantId, userId);
        access.flush();
        for (UUID farmId : wanted) access.save(AgFarmAccess.create(tenantId, userId, farmId, actor));
        return restricted ? AgFarmAccessRules.restrictedTo(wanted) : AgFarmAccessRules.UNRESTRICTED;
    }
}
