package za.co.handyflow.platform.admin.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Staff;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.Map;
import java.util.UUID;

/** Who is signed in to the admin console, as AdminJwtFilter put it there. */
final class StaffPrincipal {

    private StaffPrincipal() {}

    static Staff of(Authentication a) {
        try {
            Map<?, ?> d = a.getDetails() instanceof Map<?, ?> m ? m : Map.of();
            return new Staff(UUID.fromString(String.valueOf(a.getPrincipal())), text(d.get("email")), text(d.get("fullName")));
        } catch (RuntimeException e) {
            throw new HandyFlowException("No admin context", HttpStatus.UNAUTHORIZED, "NO_CONTEXT");
        }
    }

    private static String text(Object o) { return o == null || o.toString().isBlank() ? "unknown-admin" : o.toString(); }
}
