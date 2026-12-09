package za.co.handyflow.platform.debtcollection.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.debtcollection.application.internal.CaseScopeRules;
import za.co.handyflow.platform.debtcollection.application.internal.CaseScopeService;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Refuses any /cases/{id}/... URL for a case of a team the person is not in (unless they hold DEBTCOLLECTION_ALL_TEAMS). */
@Configuration
public class CaseScopeConfig implements WebMvcConfigurer {

    private final ObjectProvider<CaseScopeService> scope;

    public CaseScopeConfig(ObjectProvider<CaseScopeService> scope) {
        this.scope = scope;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
                CaseScopeService svc = scope.getIfAvailable();
                if (svc == null || !TenantContext.hasTenant()) return true;
                UUID caseId = CaseScopeRules.caseIdIn(request.getRequestURI());
                if (caseId != null) svc.require(TenantContext.getTenantIdAsObject(), caseId);
                return true;
            }
        }).addPathPatterns("/api/v1/debtcollection/cases/**");
    }
}
