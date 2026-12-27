package za.co.handyflow.platform.shared;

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

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    /** Optional so the filter still builds in tests that do not wire it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TokenVersions tokenVersions;

    /** Optional so the filter still builds in tests that do not wire it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MembershipVersions memberships;

    /** Optional so the filter still builds in tests that do not wire it. Without them a token of an app opens nothing. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkerApps workerApps;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<WorkerGate> workerGate;

    /** Optional so the filter still builds in tests that do not wire it. Without it a support session opens nothing. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<SupportGate> supportGate;

    /** On a request whose token was refused because the person's access changed: the answer is then 401 ACCESS_CHANGED, and the browser renews the token. */
    public static final String ACCESS_CHANGED = "handyflow.access-changed";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Guard-app requests carry a guard token (no permissions, different claims) and are handled only by GuardJwtFilter. Running this filter on them used to
        // replace the guard's authorities with an empty set.
        String uri = request.getRequestURI();
        return uri.startsWith("/api/v1/admin/") || GuardPaths.isGuardPath(uri);
    }

    /** Real tenant tokens only: admin and impersonation tokens carry no tenant version. */
    private boolean staleForTenant(String jwt) {
        if (tokenVersions == null || jwtService.isImpersonation(jwt)) return false;
        try {
            return tokenVersions.rejects(java.util.UUID.fromString(jwtService.extractTenantId(jwt)),
                    jwtService.extractTokenVersion(jwt));
        } catch (Exception e) {
            return false;
        }
    }

    /** Somebody's access was changed, suspended or ended after this token was made. */
    private boolean staleForMember(String jwt) {
        if (memberships == null || jwtService.isImpersonation(jwt)) return false;
        try {
            return memberships.refuses(java.util.UUID.fromString(jwtService.extractUserId(jwt)), jwtService.extractAccessVersion(jwt), jwtService.extractRightsAt(jwt));
        } catch (IllegalArgumentException e) {
            return false;   // no person behind it
        }
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        JwtFilterFlow.run(
                () -> {
                final String authHeader = request.getHeader("Authorization");

                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    final String jwt = authHeader.substring(7);

                    if (jwtService.isTokenValid(jwt) && !jwtService.mayActAsTenantUser(jwt)) {
                        log.warn("A guard session token was presented on a company route and was ignored");
                    } else if (jwtService.isTokenValid(jwt) && WorkerApps.isApp(jwtService.extractAudience(jwt))) {
                        worker(jwt, request);
                    } else if (jwtService.isTokenValid(jwt) && jwtService.isImpersonation(jwt)) {
                        support(jwt, request);
                    } else if (jwtService.isTokenValid(jwt) && !opens(jwt, request)) {
                        request.setAttribute(WRONG_AUDIENCE, true);
                    } else if (jwtService.isTokenValid(jwt) && (staleForTenant(jwt) || staleForMember(jwt))) {
                        request.setAttribute(ACCESS_CHANGED, true);
                    } else if (jwtService.isTokenValid(jwt)) {
                        String userId   = jwtService.extractUserId(jwt);
                        String tenantId = jwtService.extractTenantId(jwt);
                        Set<String> permissions = jwtService.extractPermissions(jwt);

                        TenantContext.setTenantId(tenantId);
                        TenantContext.setUserId(userId);
                        TenantContext.setImpersonation(false);
                        // BUG-004 fix: populate USER_NAME so getCurrentUserName()
                        // returns a real display name, not the UUID fallback.
                        String displayName = jwtService.extractName(jwt);
                        TenantContext.setUserName(displayName);

                        var authorities = permissions.stream()
                                .map(SimpleGrantedAuthority::new)
                                .collect(Collectors.toSet());

                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(
                                        userId, null, authorities
                                )
                        );
                    }
                }
                },
                e -> log.error("JWT authentication failed, continuing without authentication: {}", e.getMessage()),
                () -> { TenantContext.clear(); SecurityContextHolder.clearContext(); },
                () -> {
                    // Said here and not by the rules further down, because some addresses need no sign-in at all.
                    if (request.getAttribute(WRONG_AUDIENCE) != null) refuse(response, 403, "WRONG_AUDIENCE", "This sign-in is for another app.");
                    else if (request.getAttribute(PHONE_BLOCKED) != null) refuse(response, 401, "SESSION_ENDED", "This phone was signed out. Sign in again.");
                    else if (request.getAttribute(SUPPORT) instanceof SupportGate.Answer a) {
                        if (a.open()) SupportView.show(request, response, filterChain, a.hidden());
                        else refuse(response, a.code().equals("SUPPORT_SESSION_ENDED") ? 401 : 403, a.code(), a.message());
                    } else filterChain.doFilter(request, response);
                });
    }

    private static final String WRONG_AUDIENCE = "handyflow.wrong-audience", PHONE_BLOCKED = "handyflow.phone-blocked", SUPPORT = "handyflow.support-view";

    /** HandyFlow staff in a customer's company. The session in the database decides about this request; the token alone opens nothing. */
    private void support(String jwt, HttpServletRequest request) {
        java.util.UUID tenant = java.util.UUID.fromString(jwtService.extractTenantId(jwt));
        SupportGate gate = supportGate == null ? null : supportGate.getIfAvailable();
        String session = jwtService.extractAllClaims(jwt).get("sessionId", String.class);
        SupportGate.Answer a = gate == null || session == null ? SupportGate.Answer.closed("SUPPORT_SESSION_ENDED", "This support session has ended.")
                : gate.ask(java.util.UUID.fromString(session), tenant, request.getMethod(), request.getRequestURI());
        request.setAttribute(SUPPORT, a);
        if (!a.open()) return;
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(jwtService.extractUserId(jwt));
        TenantContext.setImpersonation(true);
        TenantContext.setUserName("HandyFlow support");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(jwtService.extractUserId(jwt), null,
                jwtService.extractPermissions(jwt).stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    private boolean opens(String jwt, HttpServletRequest request) {
        String audience = jwtService.extractAudience(jwt);
        return workerApps == null ? audience == null || WorkerApps.WEB.equals(audience) : workerApps.opens(audience, false, request.getMethod(), request.getRequestURI());
    }

    /** A token of an app of field workers. It never becomes more than the app: other addresses are refused, also the public ones. */
    private void worker(String jwt, HttpServletRequest request) {
        if (request.getRequestURI().startsWith("/api/v1/auth/")) return;   // signing in and renewing do not look at the old token
        var token = jwtService.extractWorker(jwt);
        if (workerApps == null || !workerApps.opens(jwtService.extractAudience(jwt), token.sendOnly(), request.getMethod(), request.getRequestURI())) {
            log.warn("A token of the app {} was presented on {} {} and was refused", token.app(), request.getMethod(), request.getRequestURI());
            request.setAttribute(WRONG_AUDIENCE, true);
            return;
        }
        var gate = workerGate == null ? null : workerGate.getIfAvailable();
        if (gate == null || !gate.open(token)) { request.setAttribute(PHONE_BLOCKED, true); return; }
        // Sending what was saved is still possible after the person has left; the sync itself looks at their dates.
        if (staleForTenant(jwt) || !token.sendOnly() && staleForMember(jwt)) { request.setAttribute(ACCESS_CHANGED, true); return; }
        String userId = jwtService.extractUserId(jwt);
        TenantContext.setTenantId(jwtService.extractTenantId(jwt));
        TenantContext.setUserId(userId);
        TenantContext.setUserName(jwtService.extractName(jwt));
        request.setAttribute(WorkerToken.ATTRIBUTE, token);
        var authorities = new java.util.HashSet<SimpleGrantedAuthority>();
        authorities.add(new SimpleGrantedAuthority(token.sendOnly() ? WorkerApps.SEND_AUTHORITY : WorkerApps.APP_AUTHORITY));
        if (!token.sendOnly()) jwtService.extractPermissions(jwt).forEach(p -> authorities.add(new SimpleGrantedAuthority(p)));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, authorities));
    }

    private static void refuse(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"errorCode\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}


