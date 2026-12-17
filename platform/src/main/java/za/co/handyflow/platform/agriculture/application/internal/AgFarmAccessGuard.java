package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.Target;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * Refuses an Agriculture request for a farm the signed-in user is not allowed to use. Called for every /api/v1/agriculture URL.
 * An unrestricted user (the state of every user until an owner sets a farm list) is never refused here. For a restricted user:
 * another farm, or a record of another farm, answers 404 exactly as a missing one would (so ids do not leak); a URL this check cannot
 * place is refused as well; the cross-farm summaries (dashboard, trends, profitability overview) are let through and sum only the farms the user may use, in their own services; a farm cannot be created.
 */
@Service
@RequiredArgsConstructor
public class AgFarmAccessGuard {

    private final AgFarmAccessService access;
    private final AgFarmResolver resolver;

    public void check(String method, String path, String idsParam) {
        if (!TenantContext.hasTenant()) return;
        Scope scope = access.currentScope();
        if (!scope.restricted()) return;

        Target target = AgFarmRouteRules.parse(path, idsParam);
        switch (target.kind()) {
            case EXEMPT -> { /* shared catalogue or tenant-wide setting */ }
            case COLLECTION -> {
                if (!"GET".equalsIgnoreCase(method) && !AgFarmAccessRules.mayCreateFarm(scope)) {
                    throw new HandyFlowException("Your access is limited to certain farms, so you cannot add a farm.",
                            HttpStatus.FORBIDDEN, "AG_FARM_ACCESS_CREATE");
                }
            }
            case ACCESS -> throw new HandyFlowException("Your access is limited to certain farms, so you cannot change who may use which farm.",
                    HttpStatus.FORBIDDEN, "AG_FARM_ACCESS_ADMIN");
            case SUMMARY -> { /* adds up farms: the service sums only the farms this user may use (and checks ?farmId=) */ }
            case FARM -> {
                UUID farmId = target.ids().get(0);
                if (!AgFarmAccessRules.canUse(scope, farmId)) throw new ResourceNotFoundException("Farm", farmId.toString());
            }
            case RECORD -> {
                UUID tenant = UUID.fromString(TenantContext.getTenantId());
                for (UUID id : target.ids()) {
                    UUID farm = resolver.farmOf(tenant, target.record(), id).orElse(null);
                    if (farm == null || !AgFarmAccessRules.canUse(scope, farm)) {
                        throw new ResourceNotFoundException("Record", id.toString());
                    }
                }
            }
            default -> throw new ResourceNotFoundException("Record", path);
        }
    }
}
