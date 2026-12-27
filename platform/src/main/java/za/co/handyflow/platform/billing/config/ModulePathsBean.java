package za.co.handyflow.platform.billing.config;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModulePaths;

import java.util.Optional;
import java.util.Set;

@Component
class ModulePathsBean implements ModulePaths {

    @Override public Optional<String> moduleFor(String path) { return ModuleEntitlementPaths.moduleFor(path); }

    @Override public Set<String> modules() { return ModuleEntitlementPaths.modules(); }
}
