package za.co.handyflow.platform.agriculture.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import za.co.handyflow.platform.agriculture.application.internal.AgFarmAccessGuard;

/**
 * Runs the farm access check before every Agriculture request. The guard is looked up lazily, so a controller slice test that does
 * not load it is unaffected (same shape as debtcollection's CaseScopeConfig).
 */
@Configuration
public class AgFarmAccessConfig implements WebMvcConfigurer {

    private final ObjectProvider<AgFarmAccessGuard> guard;

    public AgFarmAccessConfig(ObjectProvider<AgFarmAccessGuard> guard) {
        this.guard = guard;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
                AgFarmAccessGuard g = guard.getIfAvailable();
                if (g != null) g.check(request.getMethod(), request.getRequestURI(), request.getParameter("ids"));
                return true;
            }
        }).addPathPatterns("/api/v1/agriculture/**");
    }
}
