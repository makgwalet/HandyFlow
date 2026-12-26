package za.co.handyflow.platform.identity.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.shared.RefreshCookieUtil;

/** Gives a browser that just signed in its refresh cookie. AuthController and UserController still carry their own older copies of this. */
@Component
@RequiredArgsConstructor
class SessionCookies {

    private final RefreshTokenService refreshTokens;
    private final RefreshCookieUtil cookies;

    void start(AuthResponse session, HttpServletRequest request, HttpServletResponse response) {
        RefreshTokenService.IssuedToken t = refreshTokens.issue(session.userId(), session.tenantId(), request.getHeader("X-Device-Fingerprint"), ip(request), request.getHeader("User-Agent"));
        response.addHeader("Set-Cookie", cookies.build(t.rawToken(), t.expiresAt()).toString());
    }

    /** For a browser that may still hold another session, such as the company the person switches from. That one ends, because its cookie is overwritten. */
    void replace(String old, AuthResponse session, HttpServletRequest request, HttpServletResponse response) {
        if (old != null && !old.isBlank()) refreshTokens.revokeToken(old);
        start(session, request, response);
    }

    static String ip(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
        return ip != null && ip.length() > 64 ? ip.substring(0, 64) : ip;
    }
}
