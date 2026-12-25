package za.co.handyflow.platform.apikeys.infrastructure;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import za.co.handyflow.platform.apikeys.application.internal.PlatformApiKeyAuthService;
import za.co.handyflow.platform.apikeys.config.PlatformApiKeyProperties;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.KeyRow;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRequestRules.Outcome;
import za.co.handyflow.platform.apikeys.domain.rules.PlatformApiKeyRules;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantStanding;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Lets a request in on a platform API key (owner decision 0800, patch 1007): {@code Authorization: Bearer hfk_...}. The prefix is its own, so
 * a key is never mistaken for a user token and a user token is never mistaken for a key.
 *
 * Off unless {@code handyflow.api-keys.enabled=true}: while off this filter does nothing at all and an {@code hfk_} Bearer is simply not a valid
 * token anywhere. When on, the checks and their order are in {@link PlatformApiKeyRequestRules}. A key signs in as its company with only the
 * permissions it was given; it is never a person, so no user id is set. The secret is never logged, stored or put in an error.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformApiKeyAuthFilter extends OncePerRequestFilter {

    private final PlatformApiKeyProperties properties;
    private final PlatformApiKeyAuthService keys;
    private final TenantStanding standing;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return !properties.isEnabled() || PlatformApiKeyRequestRules.presented(request.getHeader("Authorization")) == null;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain chain)
            throws ServletException, IOException {
        try {
            String presented = PlatformApiKeyRequestRules.presented(request.getHeader("Authorization"));
            String method = request.getMethod();
            String path = request.getRequestURI();
            PlatformApiKeyRules.Parsed parsed = PlatformApiKeyRules.parse(presented);
            KeyRow row = parsed == null ? null : keys.find(parsed.id());
            List<String> routes = row == null ? List.of() : properties.getRoutes().getOrDefault(row.integration(), List.of());
            PlatformApiKeyRequestRules.Standing level = row == null ? PlatformApiKeyRequestRules.Standing.FULL : standingOf(row);
            Outcome outcome = PlatformApiKeyRequestRules.check(presented, row, properties.getEnvironment(), method, path, routes, level, Instant.now());

            if (row != null && outcome != Outcome.MALFORMED && outcome != Outcome.UNKNOWN_KEY) {
                try {
                    keys.record(row.tenantId(), row.id(), method, path, outcome, request.getRemoteAddr());
                    if (outcome == Outcome.OK) keys.used(row.tenantId(), row.id());
                } catch (Exception e) {
                    // The history must not decide whether a call goes through, but a call with no history is not allowed either.
                    log.error("[PlatformApiKeyAuthFilter] Could not write the access history: {}", e.getClass().getSimpleName());
                    refuse(response, 503, "The access history could not be written. Try again.");
                    return;
                }
            }
            if (outcome != Outcome.OK) {
                refuse(response, outcome.status(), outcome.message());
                return;
            }

            TenantContext.setTenantId(row.tenantId().toString());
            TenantContext.setUserName("API key: " + row.integration());
            var authorities = PlatformApiKeyRequestRules.authorities(row.permissions()).stream().map(SimpleGrantedAuthority::new).toList();
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("apikey:" + row.id(), null, authorities));
            chain.doFilter(request, response);
        } catch (Exception e) {
            log.error("[PlatformApiKeyAuthFilter] API key authentication failed: {}", e.getClass().getSimpleName());
            if (!response.isCommitted()) refuse(response, 401, "Invalid or expired API key.");
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private PlatformApiKeyRequestRules.Standing standingOf(KeyRow row) {
        return switch (standing.levelOf(row.tenantId())) {
            case FULL -> PlatformApiKeyRequestRules.Standing.FULL;
            case READ_ONLY -> PlatformApiKeyRequestRules.Standing.READ_ONLY;
            case BLOCKED -> PlatformApiKeyRequestRules.Standing.BLOCKED;
        };
    }

    private void refuse(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"message\":\"" + message.replace("\"", "'") + "\"}");
    }
}
