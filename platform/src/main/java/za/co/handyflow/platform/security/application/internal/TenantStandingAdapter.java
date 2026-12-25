package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantStanding;

import java.util.UUID;

/** Answers {@link TenantStanding} from the company's subscription: suspended means read only, cancelled means refused. */
@Component
@RequiredArgsConstructor
public class TenantStandingAdapter implements TenantStanding {

    private final TenantAccessService access;

    @Override
    public Level levelOf(UUID tenantId) {
        return switch (access.accessFor(tenantId)) {
            case FULL -> Level.FULL;
            case RESTRICTED -> Level.READ_ONLY;
            case BLOCKED -> Level.BLOCKED;
        };
    }
}
