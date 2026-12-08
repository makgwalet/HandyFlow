package za.co.handyflow.platform.fleet.application.internal;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.dto.DriverResponse;

/** Applies {@link PersonalIdMask} to driver responses according to who is asking. No signed-in caller sees the masked form. */
@Component
public class DriverIdAccess {

    public DriverResponse apply(DriverResponse r) {
        if (r == null || canSeeFull()) return r;
        return r.withIdNumber(PersonalIdMask.mask(r.idNumber()));
    }

    private boolean canSeeFull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && PersonalIdMask.canSeeFull(
                auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }
}
