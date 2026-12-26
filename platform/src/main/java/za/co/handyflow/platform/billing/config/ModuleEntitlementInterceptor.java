package za.co.handyflow.platform.billing.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.HandlerInterceptor;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Checks the module of every request under a prefix in {@link ModuleEntitlementPaths}: refuses when the module is enforced, otherwise writes a report line. */
@Slf4j
class ModuleEntitlementInterceptor implements HandlerInterceptor {

    private final ObjectProvider<FeatureGuard> featureGuard;
    private final EntitlementMode mode;
    private final ConcurrentHashMap<String, AtomicLong> reported = new ConcurrentHashMap<>();

    ModuleEntitlementInterceptor(ObjectProvider<FeatureGuard> featureGuard, EntitlementMode mode) {
        this.featureGuard = featureGuard;
        this.mode = mode;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        FeatureGuard guard = featureGuard.getIfAvailable();
        if (guard == null || !TenantContext.hasTenant()) return true;
        String key = ModuleEntitlementPaths.moduleFor(request.getRequestURI()).orElse(null);
        if (key == null) return true;
        if (mode.enforces(key)) guard.requireModule(key);
        else guard.requireAccount(key);   // read-only and restricted cover every module once they are switched on
        report(guard, key, request.getRequestURI());
        return true;
    }

    /** One line for a request that got through but would be refused with this module, or the free-core rule, switched on. A failure here refuses nothing. */
    private void report(FeatureGuard guard, String key, String path) {
        UUID tenant = TenantContext.getTenantIdAsObject().getValue();
        try {
            Verdict v = guard.reportVerdict(key);
            if (v == Verdict.ALLOW) return;
            long n = reported.computeIfAbsent(tenant + "|" + key, k -> new AtomicLong()).incrementAndGet();
            if (n == 1 || n % 100 == 0) {
                log.warn("ENTITLEMENT-REPORT tenant={} module={} would be refused when enforcement is on (reason={}, path={}, occurrences={})",
                        tenant, key, v, path, n);
            }
        } catch (RuntimeException e) {
            log.warn("ENTITLEMENT-REPORT could not check tenant={} module={}: {}", tenant, key, e.getMessage());
        }
    }
}
