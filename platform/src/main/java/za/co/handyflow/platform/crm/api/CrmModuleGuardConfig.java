package za.co.handyflow.platform.crm.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.TenantContext;

/**
 * Module entitlement for the whole CRM API in one place (audit 1.4). Only three of the 24 CRM controllers called
 * FeatureGuard.requireModule, so opportunities, contacts, webhooks, workflows, campaigns, API keys, reports, merge,
 * consent and the rest answered for any tenant, with or without CRM.
 *
 * One interceptor on /api/v1/crm/** covers all of them, the way ClinicModuleGuardConfig does for Clinic. The three
 * controllers that already call the guard keep doing so; checking twice is harmless.
 *
 * Not covered on purpose: /api/v1/public/crm/leads (the website capture endpoint, which has no logged-in tenant).
 * Requests with no tenant are left to Spring Security. With no FeatureGuard bean (a controller slice test) it is skipped.
 */
@Configuration
public class CrmModuleGuardConfig implements WebMvcConfigurer {

    static final String MODULE_KEY = "crm";

    private final ObjectProvider<FeatureGuard> featureGuard;

    public CrmModuleGuardConfig(ObjectProvider<FeatureGuard> featureGuard) {
        this.featureGuard = featureGuard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
                FeatureGuard guard = featureGuard.getIfAvailable();
                if (guard != null && TenantContext.hasTenant()) {
                    guard.requireModule(MODULE_KEY);   // throws 402 or 403 as a ResponseStatusException
                }
                return true;
            }
        }).addPathPatterns("/api/v1/crm/**");
    }
}
