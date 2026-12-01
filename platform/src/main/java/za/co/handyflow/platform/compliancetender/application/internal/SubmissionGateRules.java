package za.co.handyflow.platform.compliancetender.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * What must be true before a tender is marked Submitted, as plain words. Pure: it is given the facts and judges them.
 * <p>
 * Three kinds of finding, because they are treated differently (decision of 2026-12-01):
 * <ul>
 *   <li><b>Blockers</b> cannot be overridden. A mandatory requirement that is Missing or not yet reviewed, and a disqualifying requirement that is not met,
 *       stop the submission outright.</li>
 *   <li><b>Overridable</b> findings are about the package: none built, still a draft, or out of date. The person may go ahead with a written reason, which is
 *       kept with the submission snapshot.</li>
 *   <li><b>Notes</b> are optional requirements still open. They are shown and never stop anything.</li>
 * </ul>
 * A requirement is open while it is MISSING or PENDING_REVIEW; NOT_APPLICABLE and MET are settled. The newest package is the one that counts.
 */
public final class SubmissionGateRules {

    private SubmissionGateRules() {}

    /** The newest package as it stands against the tender now. {@code outOfDate} comes from comparing its fingerprint with the tender today. */
    public record PackageFacts(int versionNo, boolean submissionReady, boolean outOfDate, List<String> outOfDateReasons) {}

    /** One requirement line as the gate sees it. */
    public record RequirementFacts(String description, String status, boolean mandatory, boolean disqualifying) {
        boolean open() { return "MISSING".equals(status) || "PENDING_REVIEW".equals(status); }
    }

    public record Assessment(List<String> blockers, List<String> overridable, List<String> notes) {
        public static final Assessment CLEAR = new Assessment(List.of(), List.of(), List.of());
        public static Assessment blocked(String... blockers) { return new Assessment(List.of(blockers), List.of(), List.of()); }
        public static Assessment overridable(String... issues) { return new Assessment(List.of(), List.of(issues), List.of()); }
    }

    /** Shortest reason accepted to go ahead despite overridable findings. */
    public static final int MIN_REASON_LENGTH = 10;

    public static Assessment assess(List<RequirementFacts> requirements, PackageFacts latestPackage) {
        List<String> blockers = new ArrayList<>();
        List<String> notes = new ArrayList<>();

        List<RequirementFacts> disqualifying = requirements.stream().filter(r -> r.disqualifying() && r.open()).toList();
        if (!disqualifying.isEmpty()) {
            blockers.add((disqualifying.size() == 1 ? "1 disqualifying requirement is not met" : disqualifying.size() + " disqualifying requirements are not met")
                    + " (" + names(disqualifying) + "), so the bid would be ineligible.");
        }
        List<RequirementFacts> mandatory = requirements.stream().filter(r -> r.mandatory() && !r.disqualifying() && r.open()).toList();
        long missing = mandatory.stream().filter(r -> "MISSING".equals(r.status())).count();
        long pending = mandatory.size() - missing;
        if (missing > 0) blockers.add(missing == 1 ? "1 mandatory requirement is marked Missing." : missing + " mandatory requirements are marked Missing.");
        if (pending > 0) blockers.add(pending == 1 ? "1 mandatory requirement has not been reviewed yet." : pending + " mandatory requirements have not been reviewed yet.");

        long optionalOpen = requirements.stream().filter(r -> !r.mandatory() && !r.disqualifying() && r.open()).count();
        if (optionalOpen > 0) notes.add(optionalOpen == 1 ? "1 optional requirement is still open." : optionalOpen + " optional requirements are still open.");

        List<String> overridable = new ArrayList<>();
        if (latestPackage == null) {
            overridable.add("No submission package has been built for this tender.");
        } else {
            if (!latestPackage.submissionReady()) overridable.add("The newest package (version " + latestPackage.versionNo() + ") is a draft and is not marked ready to submit.");
            if (latestPackage.outOfDate()) {
                String why = latestPackage.outOfDateReasons() == null || latestPackage.outOfDateReasons().isEmpty() ? "" : " " + String.join(". ", latestPackage.outOfDateReasons()) + ".";
                overridable.add("The newest package (version " + latestPackage.versionNo() + ") is out of date." + why);
            }
        }
        return new Assessment(blockers, overridable, notes);
    }

    /** Up to three requirement names, then "and N more", so one message stays readable. */
    static String names(List<RequirementFacts> list) {
        List<String> first = list.stream().limit(3).map(r -> r.description() == null ? "unnamed" : r.description().trim()).toList();
        String joined = String.join("; ", first);
        return list.size() > 3 ? joined + "; and " + (list.size() - 3) + " more" : joined;
    }

    /** True when the person has given a usable reason for going ahead. */
    public static boolean hasReason(String reason) {
        return reason != null && reason.trim().length() >= MIN_REASON_LENGTH;
    }
}
