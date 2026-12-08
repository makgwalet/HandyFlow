package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.Collection;
import java.util.Set;

/** Who may see an engagement when engagement scoping is on. Pure. */
public final class EngagementAccessRules {
    private EngagementAccessRules() {}

    /** Holders of these see every engagement, scoping or not. */
    public static final Set<String> SEES_ALL = Set.of("AUDIT_ADMIN", "AUDIT_HEAD_APPROVE");

    public static boolean seesAll(Collection<String> authorities) {
        return authorities != null && authorities.stream().anyMatch(SEES_ALL::contains);
    }

    /** With scoping off everyone with audit access sees it; with it on, only people who see all, are assigned, or created it. */
    public static boolean mayView(boolean scopingOn, boolean seesAll, boolean assigned, boolean creator) {
        return !scopingOn || seesAll || assigned || creator;
    }
}
