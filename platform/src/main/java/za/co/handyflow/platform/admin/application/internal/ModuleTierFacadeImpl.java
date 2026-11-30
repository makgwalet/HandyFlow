package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.ModuleTierFacade;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class ModuleTierFacadeImpl implements ModuleTierFacade {

    private final ModuleTierService tiers;

    @Override
    public Optional<String> currentTier(UUID tenantId, String moduleKey) {
        return Optional.ofNullable(tiers.currentTierCode(tenantId, moduleKey));
    }
}
