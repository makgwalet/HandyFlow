package za.co.handyflow.platform.complianceservices.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * What must be true before a client tender is marked Submitted, as plain words: the practice-side counterpart of compliancetender.SubmissionGateRules, without
 * the package checks (a client tender has no package builder).
 * <ul>
 *   <li><b>Blockers</b> cannot be overridden: a mandatory requirement that is Missing or not yet reviewed, and a disqualifying requirement that is not met.</li>
 *   <li><b>Notes</b> are optional requirements still open. They are shown and never stop anything.</li>
 * </ul>
 * A requirement is open while MISSING or PENDING_REVIEW; NOT_APPLICABLE and MET are settled. (Before 2026-12-01 any open line could be overridden with a written
 * reason; with the flags in place a mandatory or disqualifying line cannot, so there is nothing left on this side to override.)
 */
public final class ClientTenderGateRules {

    private ClientTenderGateRules() {}

    public record RequirementFacts(String description, String status, boolean mandatory, boolean disqualifying) {
        boolean open() { return "MISSING".equals(status) || "PENDING_REVIEW".equals(status); }
    }

    public record Assessment(List<String> blockers, List<String> notes) {}

    public static Assessment assess(List<RequirementFacts> requirements) {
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
        return new Assessment(blockers, notes);
    }

    /** Up to three requirement names, then "and N more", so one message stays readable. */
    static String names(List<RequirementFacts> list) {
        List<String> first = list.stream().limit(3).map(r -> r.description() == null ? "unnamed" : r.description().trim()).toList();
        String joined = String.join("; ", first);
        return list.size() > 3 ? joined + "; and " + (list.size() - 3) + " more" : joined;
    }
}
