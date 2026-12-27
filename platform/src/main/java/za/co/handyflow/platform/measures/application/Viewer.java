package za.co.handyflow.platform.measures.application;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Who looks: the company, the person and the rights. In a request they come from the token; for a report that is made later they are read again ({@link Recipients}).
 *
 * @param person null for a support session, which has rights of its own and no home page
 */
public record Viewer(TenantId tenant, UUID person, Set<String> held) {

    public static Viewer signedIn() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        Set<String> held = a == null ? Set.of() : a.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toUnmodifiableSet());
        UUID person = null;
        String id = TenantContext.getUserId();
        if (id != null && !TenantContext.isImpersonation()) try { person = UUID.fromString(id); } catch (IllegalArgumentException e) { /* a sign-in that is not a person of the company */ }
        return new Viewer(TenantContext.getTenantIdAsObject(), person, held);
    }

    public boolean has(String right) { return held.contains(right); }
}
