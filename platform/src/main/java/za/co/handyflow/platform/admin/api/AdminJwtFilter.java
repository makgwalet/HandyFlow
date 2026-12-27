package za.co.handyflow.platform.admin.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.Session;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.State;

import java.io.IOException;
import java.util.Map;

/** Every admin route: a valid admin token of the right sign-in step, turned into the authorities of the role in it. */
@Component
@RequiredArgsConstructor
public class AdminJwtFilter extends OncePerRequestFilter {

    private static final String AUTH = "/api/v1/admin/auth/";

    private final AdminTokenService tokens;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/v1/admin/") || path.equals(AUTH + "login") || path.equals(AUTH + "verify-totp");
    }

    /** How far the sign-in must have got for this path. Everything not named here needs a finished one. */
    private static State required(String path) {
        return switch (path) {
            case AUTH + "totp/setup", AUTH + "totp/confirm" -> State.PARTIAL;
            case AUTH + "password" -> State.PASSWORD_CHANGE;
            default -> State.AUTHENTICATED;
        };
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            refuse(response, HttpServletResponse.SC_UNAUTHORIZED, "Admin token required");
            return;
        }
        Session session = tokens.read(header.substring(7)).orElse(null);
        if (session == null) {
            refuse(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired admin token");
            return;
        }
        if (session.state() != required(request.getRequestURI())) {
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "This token is for a different sign-in step");
            return;
        }

        // principal = adminId (UUID string): controllers read it with authentication.getPrincipal(). Email and name go in the details map.
        var auth = new UsernamePasswordAuthenticationToken(session.adminId().toString(), null,
                session.authorities().stream().map(a -> new SimpleGrantedAuthority(a.name())).toList());
        auth.setDetails(Map.of(
                "email",    session.email()    != null ? session.email()    : "",
                "fullName", session.fullName() != null ? session.fullName() : ""));
        SecurityContextHolder.getContext().setAuthentication(auth);
        za.co.handyflow.platform.shared.TenantSession.systemForThisRequest("platform-staff-console");
        chain.doFilter(request, response);
    }

    /** Written directly, not with sendError: the error page is itself behind sign-in, which turned a 401 into a 403. */
    private static void refuse(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"success\":false,\"message\":\"" + message + "\"}");
    }
}
