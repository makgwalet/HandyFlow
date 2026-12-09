package za.co.handyflow.platform.bookkeeping.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.bookkeeping.application.internal.BkClientAccessRules;
import za.co.handyflow.platform.bookkeeping.application.internal.BkClientAccessService;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * Client-level access for the staff API in one place (audit B10). A URL that names a client ({@code /clients/{id}/...}), a
 * record of a client ({@code /periods/{id}}, {@code /journal-entries/{id}} ...) or carries {@code ?clientId=} is refused
 * unless the person holds BOOKKEEPING_ALL_CLIENTS or is assigned to that client. Lists and requests that carry the client in
 * the body are checked in the services. The client portal (a different URL tree) is not affected.
 */
@Configuration
public class BkClientAccessConfig implements WebMvcConfigurer {

    private final ObjectProvider<BkClientAccessService> access;

    public BkClientAccessConfig(ObjectProvider<BkClientAccessService> access) {
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
                BkClientAccessService svc = access.getIfAvailable();
                if (svc == null || !TenantContext.hasTenant()) return true;
                String path = request.getRequestURI();
                var tenant = TenantContext.getTenantIdAsObject();
                UUID clientId = BkClientAccessRules.clientIdIn(path);
                if (clientId != null) svc.require(tenant, clientId);
                String[] record = BkClientAccessRules.resourceIn(path);
                if (record != null) svc.requireForRecord(tenant, record[0], UUID.fromString(record[1]));
                String param = request.getParameter("clientId");
                if (param != null) {
                    try { svc.require(tenant, UUID.fromString(param)); } catch (IllegalArgumentException ignored) { /* the controller rejects it */ }
                }
                return true;
            }
        }).addPathPatterns("/api/v1/bookkeeping/**").excludePathPatterns("/api/v1/bookkeeping/portal/**");
    }
}
