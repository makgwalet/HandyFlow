package za.co.handyflow.platform.complianceservices.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * What must be true before a client tender is marked Submitted, as plain words: the practice-side counterpart of compliancetender.SubmissionGateRules, without
 * the package checks (a client tender has no package builder). A requirement is open while MISSING or PENDING_REVIEW. The person may go ahead anyway with a
 * written reason, which is kept with the snapshot and the audit trail.
 */
public final class ClientTenderGateRules {

    private ClientTenderGateRules() {}

    public static final int MIN_REASON_LENGTH = 10;

    public static List<String> issues(List<String> requirementStatuses) {
        List<String> out = new ArrayList<>();
        long missing = requirementStatuses.stream().filter("MISSING"::equals).count();
        long pending = requirementStatuses.stream().filter("PENDING_REVIEW"::equals).count();
        if (missing > 0) out.add(missing == 1 ? "1 requirement is marked Missing." : missing + " requirements are marked Missing.");
        if (pending > 0) out.add(pending == 1 ? "1 requirement has not been reviewed yet." : pending + " requirements have not been reviewed yet.");
        return out;
    }

    public static boolean hasReason(String reason) {
        return reason != null && reason.trim().length() >= MIN_REASON_LENGTH;
    }
}
