package za.co.handyflow.platform.auditpractice.application.internal;

/** Rules for the engagement quality review: the reviewer is the engagement's quality reviewer; the team answers; the reviewer clears and signs. */
public final class QualityReviewRules {
    private QualityReviewRules() {}

    public static String raiseProblem(boolean isReviewer, boolean signedOff, String point) {
        if (signedOff) return "The quality review has been signed off";
        if (!isReviewer) return "Only the engagement's quality reviewer can raise points";
        if (point == null || point.isBlank()) return "Write the point";
        if (point.length() > 5_000) return "The point is too long (5 000 characters at most)";
        return null;
    }

    public static String answerProblem(boolean isReviewer, boolean signedOff, String status, String response) {
        if (signedOff) return "The quality review has been signed off";
        if (isReviewer) return "The quality reviewer cannot answer their own point";
        if (!"OPEN".equals(status)) return "Only an open point can be answered";
        if (response == null || response.isBlank()) return "Write the response";
        return null;
    }

    public static String clearProblem(boolean isReviewer, boolean signedOff, String status) {
        if (signedOff) return "The quality review has been signed off";
        if (!isReviewer) return "Only the engagement's quality reviewer can clear points";
        if (!"ANSWERED".equals(status)) return "Only an answered point can be cleared";
        return null;
    }

    public static String reopenProblem(boolean isReviewer, boolean signedOff, String status) {
        if (signedOff) return "The quality review has been signed off";
        if (!isReviewer) return "Only the engagement's quality reviewer can send a point back";
        if (!"ANSWERED".equals(status)) return "Only an answered point can be sent back";
        return null;
    }

    public static String signoffProblem(boolean isReviewer, boolean signedOff, int notCleared, String scopeNote) {
        if (signedOff) return "The quality review has already been signed off";
        if (!isReviewer) return "Only the engagement's quality reviewer can sign off";
        if (notCleared > 0) return notCleared + (notCleared == 1 ? " point is" : " points are") + " not cleared yet";
        if (scopeNote == null || scopeNote.isBlank()) return "Record what was reviewed";
        return null;
    }
}
