package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rules for the record of a joint audit. Pure, so tested without Spring or a database. The open points are prompts drawn from the
 * IRBA guide on joint audit engagements (revised May 2024); an empty list does not mean the engagement complies with anything.
 */
public final class JointAuditRules {

    private JointAuditRules() {}

    public static final Set<String> BASES = Set.of("BUSINESS_UNIT", "LOCATION", "ACCOUNT", "OTHER");
    public static final List<String> STAGES = List.of("PLANNING", "EXECUTION", "COMPLETION");
    public static final Set<String> METHODS = Set.of("WORKING_PAPER_REVIEW", "INQUIRY_ONLY");

    public static String arrangementProblem(LocalDate agreementOn, String ref, String disputeProcess, LocalDate today) {
        if (agreementOn != null && agreementOn.isAfter(today)) return "The agreement date cannot be in the future";
        if (ref != null && ref.trim().length() > 300) return "Where the agreement is kept is too long (300 characters at most)";
        if (disputeProcess != null && disputeProcess.length() > 5000) return "The process for differences is too long (5 000 characters at most)";
        return null;
    }

    public static String firmProblem(String name, String partner, LocalDate independenceOn, LocalDate qualityOn, String qualityNote, LocalDate today) {
        if (name == null || name.isBlank()) return "Give the firm's name";
        if (name.trim().length() > 200) return "The firm name is too long (200 characters at most)";
        if (partner != null && partner.trim().length() > 200) return "The partner's name is too long (200 characters at most)";
        if ((independenceOn != null && independenceOn.isAfter(today)) || (qualityOn != null && qualityOn.isAfter(today))) return "A date cannot be in the future";
        if (qualityNote != null && qualityNote.length() > 5000) return "The quality management note is too long (5 000 characters at most)";
        return null;
    }

    public static String allocationProblem(String area, String basis, LocalDate agreedOn, LocalDate toldOn, LocalDate today) {
        if (area == null || area.isBlank()) return "Say which area of the audit this is";
        if (area.trim().length() > 300) return "The area is too long (300 characters at most)";
        if (basis == null || !BASES.contains(basis)) return "Choose how the work is divided";
        if ((agreedOn != null && agreedOn.isAfter(today)) || (toldOn != null && toldOn.isAfter(today))) return "A date cannot be in the future";
        if (toldOn != null && agreedOn == null) return "Give the date the division was agreed before the date those charged with governance were told";
        if (toldOn != null && toldOn.isBefore(agreedOn)) return "Those charged with governance cannot have been told before it was agreed";
        return null;
    }

    public static String crossReviewProblem(String stage, String method, String items, String reviewer, LocalDate reviewedOn, LocalDate today) {
        if (stage == null || !STAGES.contains(stage)) return "Choose the stage of the audit";
        if (method == null || !METHODS.contains(method)) return "Choose how the review was done";
        if (items == null || items.isBlank()) return "Say what was reviewed";
        if (items.length() > 5000) return "The list of what was reviewed is too long (5 000 characters at most)";
        if (reviewer == null || reviewer.isBlank()) return "Say who did the review";
        if (reviewer.trim().length() > 200) return "The reviewer's name is too long (200 characters at most)";
        if (reviewedOn == null) return "Give the date of the review";
        if (reviewedOn.isAfter(today)) return "The review date cannot be in the future";
        return null;
    }

    public static String differenceProblem(String topic, String detail, LocalDate raisedOn, LocalDate today) {
        if (topic == null || topic.isBlank()) return "Say what the difference of opinion is about";
        if (topic.trim().length() > 300) return "The topic is too long (300 characters at most)";
        if (detail != null && detail.length() > 5000) return "The detail is too long (5 000 characters at most)";
        if (raisedOn == null) return "Give the date it was raised";
        if (raisedOn.isAfter(today)) return "The date raised cannot be in the future";
        return null;
    }

    public static String resolveProblem(String currentStatus, String newStatus, String resolution, LocalDate resolvedOn, LocalDate raisedOn, LocalDate today) {
        if (!"OPEN".equals(currentStatus)) return "This difference has already been closed";
        if (!"RESOLVED".equals(newStatus) && !"UNRESOLVED".equals(newStatus)) return "Choose resolved or not resolved";
        if (resolution == null || resolution.isBlank()) return "Record how it was resolved, or what happens as it could not be";
        if (resolution.length() > 5000) return "The resolution is too long (5 000 characters at most)";
        if (resolvedOn == null) return "Give the date";
        if (resolvedOn.isAfter(today)) return "The date cannot be in the future";
        if (raisedOn != null && resolvedOn.isBefore(raisedOn)) return "It cannot be closed before it was raised";
        return null;
    }

    /** What the file still seems to lack, as questions for the engagement team. */
    public record Facts(boolean agreementRecorded, boolean disputeProcessRecorded, List<String> firmNames, boolean ownFirmPresent,
                        List<String> firmsWithoutIndependence, List<String> firmsWithoutQualityCheck,
                        int allocations, int allocationsNotAgreed, int allocationsNotToldGovernance,
                        Set<String> workingPaperReviews, int inquiryOnlyReviews, int openDifferences, int unresolvedDifferences, boolean archiveConfirmed) {}

    public static String reviewKey(String stage, String firmName) { return stage + "|" + (firmName == null ? "" : firmName.trim().toLowerCase(Locale.ROOT)); }

    public static List<String> openPoints(Facts f) {
        List<String> p = new ArrayList<>();
        if (f.firmNames().size() < 2) p.add("A joint audit has two or more firms. Add the other firm or firms");
        if (!f.ownFirmPresent()) p.add("Mark which of the firms is yours");
        if (!f.agreementRecorded()) p.add("Record the joint auditors' agreement, if there is one, and where it is kept");
        if (!f.disputeProcessRecorded()) p.add("Record the process for resolving differences of opinion; it is best agreed before planning");
        for (String n : f.firmsWithoutIndependence()) p.add("Record the independence confirmation for " + n);
        for (String n : f.firmsWithoutQualityCheck()) p.add("Record how you considered the quality management of " + n);
        if (f.allocations() == 0) p.add("Record how the work is divided between the firms");
        if (f.allocationsNotAgreed() > 0) p.add(f.allocationsNotAgreed() + " area(s) of work have no agreement date");
        if (f.allocationsNotToldGovernance() > 0) p.add(f.allocationsNotToldGovernance() + " area(s) of work have not been communicated to those charged with governance");
        for (String stage : STAGES)
            for (String n : f.firmNames())
                if (!f.workingPaperReviews().contains(reviewKey(stage, n))) p.add("No working paper cross-review of " + n + " at " + stage.toLowerCase(Locale.ROOT) + " is recorded");
        if (f.inquiryOnlyReviews() > 0) p.add(f.inquiryOnlyReviews() + " cross-review(s) were by inquiry only; the guide expects a review of the working papers");
        if (f.openDifferences() > 0) p.add(f.openDifferences() + " difference(s) of opinion are still open");
        if (f.unresolvedDifferences() > 0) p.add(f.unresolvedDifferences() + " difference(s) were closed as not resolved; consider the effect on the report");
        if (!f.archiveConfirmed()) p.add("Record the date the joint auditors confirmed archiving of the file");
        return p;
    }
}
