package za.co.handyflow.platform.billing.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.billing.FeatureGuard;

/**
 * Module entitlement for the staff APIs listed in {@link ModuleEntitlementPaths}, in one place, the same way
 * ClinicModuleGuardConfig does for Clinic.
 *
 * Mode is set by handyflow.entitlement.enforce:
 *  false (default) = report only: a request the tenant is not entitled to is logged as a warning and allowed;
 *  true            = enforce: FeatureGuard.requireModule throws 402/403.
 * handyflow.entitlement.enforce-modules (comma-separated keys, e.g. "security") enforces just those modules
 * while the global flag stays off.
 * Modules in ModuleEntitlementPaths.REPORT_ONLY (no catalogue row) are reported even when enforcing.
 * Run in report mode first and check the log for "ENTITLEMENT-REPORT" lines, because trial, internal and demo
 * tenants may use a module without a subscription row and would be locked out by enforcing straight away.
 */
@Configuration
public class ModuleEntitlementInterceptorConfig implements WebMvcConfigurer {

    private final ObjectProvider<FeatureGuard> featureGuard;
    private final EntitlementMode mode;

    public ModuleEntitlementInterceptorConfig(ObjectProvider<FeatureGuard> featureGuard,
                                              @Value("${handyflow.entitlement.enforce:false}") boolean enforce,
                                              @Value("${handyflow.entitlement.enforce-modules:}") String enforceModules) {
        this.featureGuard = featureGuard;
        this.mode = new EntitlementMode(enforce, enforceModules);
    }

    /** So GET /me/access tells the web what is refused today, not what might be one day. */
    @Bean
    RefusedToday refusedToday() { return mode::refusesToday; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleEntitlementInterceptor(featureGuard, mode)).addPathPatterns("/api/v1/**");
    }
}
