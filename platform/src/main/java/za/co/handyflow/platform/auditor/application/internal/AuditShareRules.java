package za.co.handyflow.platform.auditor.application.internal;

import java.util.Objects;
import java.util.UUID;

/** Whether an auditor's access can see a share. Pure, so it is tested without Spring. */
public final class AuditShareRules {

    private AuditShareRules() {}

    /** A share with no engagement is shown to every auditor access of the business (the original behaviour). A share for an engagement is shown only to access belonging to that engagement. */
    public static boolean visibleTo(UUID shareEngagementId, UUID grantEngagementId) {
        return shareEngagementId == null || Objects.equals(shareEngagementId, grantEngagementId);
    }
}
