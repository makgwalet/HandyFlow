package za.co.handyflow.platform.compliancetender.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * What must be true before a tender is marked Submitted, as plain words. Pure: it is given the facts and judges them.
 * <p>
 * A requirement line is open while it is MISSING or still PENDING_REVIEW. Every line counts for now: there is no "mandatory" flag on a
 * tender requirement yet (audit D1). When one is added, only mandatory lines should block, and the rest should warn.
 * <p>
 * The newest package is the one that counts. Submission is not blocked outright by these issues: the person may go ahead with a written
 * reason, which is kept with the submission snapshot.
 */
public final class SubmissionGateRules {

    private SubmissionGateRules() {}

    /** The newest package as it stands against the tender now. {@code outOfDate} comes from comparing its fingerprint with the tender today. */
    public record PackageFacts(int versionNo, boolean submissionReady, boolean outOfDate, List<String> outOfDateReasons) {}

    /** Shortest reason accepted to go ahead despite the issues. */
    public static final int MIN_REASON_LENGTH = 10;

    public static List<String> issues(List<String> requirementStatuses, PackageFacts latestPackage) {
        List<String> out = new ArrayList<>();
        long missing = requirementStatuses.stream().filter("MISSING"::equals).count();
        long pending = requirementStatuses.stream().filter("PENDING_REVIEW"::equals).count();
        if (missing > 0) out.add(missing == 1 ? "1 requirement is marked Missing." : missing + " requirements are marked Missing.");
        if (pending > 0) out.add(pending == 1 ? "1 requirement has not been reviewed yet." : pending + " requirements have not been reviewed yet.");
        if (latestPackage == null) {
            out.add("No submission package has been built for this tender.");
        } else {
            if (!latestPackage.submissionReady()) out.add("The newest package (version " + latestPackage.versionNo() + ") is a draft and is not marked ready to submit.");
            if (latestPackage.outOfDate()) {
                String why = latestPackage.outOfDateReasons() == null || latestPackage.outOfDateReasons().isEmpty() ? "" : " " + String.join(". ", latestPackage.outOfDateReasons()) + ".";
                out.add("The newest package (version " + latestPackage.versionNo() + ") is out of date." + why);
            }
        }
        return out;
    }

    /** True when the person has given a usable reason for going ahead. */
    public static boolean hasReason(String reason) {
        return reason != null && reason.trim().length() >= MIN_REASON_LENGTH;
    }
}
