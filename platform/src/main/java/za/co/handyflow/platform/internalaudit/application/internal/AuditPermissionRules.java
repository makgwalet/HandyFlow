package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.Collection;

/**
 * Which permission a workpaper step needs. The status endpoint serves four actions, so the endpoint lets in anyone who may prepare or review
 * and this decides per action: PREPARE and REOPEN need AUDIT_MANAGE; REVIEW and SIGN_OFF need AUDIT_WORKPAPER_REVIEW or AUDIT_MANAGE
 * (the old permission still works until it is removed from roles). Pure logic, no database.
 */
public final class AuditPermissionRules {
    private AuditPermissionRules() {}

    public static final String MANAGE = "AUDIT_MANAGE", REVIEW = "AUDIT_WORKPAPER_REVIEW";

    public static boolean mayDoWorkpaperAction(String action, Collection<String> authorities) {
        if (authorities.contains(MANAGE)) return true;
        return ("REVIEW".equals(action) || "SIGN_OFF".equals(action)) && authorities.contains(REVIEW);
    }
}
