package za.co.handyflow.platform.identity.verified;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.HandlerInterceptor;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Refuses the requests of {@link VerifiedEmailPaths} while the person who makes them has not confirmed their address. Work that HandyFlow does by itself, such as reminders, has no person and goes on. */
@RequiredArgsConstructor
class VerifiedEmailInterceptor implements HandlerInterceptor {

    /** Asked for at each request: a test that loads one controller only has none. */
    private final ObjectProvider<VerifiedEmail> verified;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // A support session is HandyFlow staff, not the person whose company it is.
        if (!TenantContext.hasTenant() || TenantContext.getUserId() == null || TenantContext.isImpersonation()) return true;
        VerifiedEmail check = verified.getIfAvailable();
        if (check == null) return true;
        VerifiedEmailPaths.of(request.getMethod(), request.getRequestURI())
                .ifPresent(action -> check.require(UUID.fromString(TenantContext.getTenantId()), TenantContext.getCurrentUserId(), action));
        return true;
    }
}
