package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;

/** Rules for the firm's report on an engagement: the firm writes it, a partner other than the drafter approves, issuing records the date. */
public final class ReportRules {
    private ReportRules() {}

    public static String bodyProblem(String body) {
        if (body == null || body.isBlank()) return "Write the report";
        if (body.length() > 200_000) return "The report is too long (200 000 characters at most)";
        return null;
    }

    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "An approved report cannot be changed; withdraw the approval or write a new version";
    }

    public static String approveProblem(String status, Object drafter, Object approver, String approverTeamRole, LocalDate reportDate) {
        if (!"DRAFT".equals(status)) return "Only a draft can be approved";
        if (!"PARTNER".equals(approverTeamRole)) return "Only a partner on the engagement team can approve the report";
        if (approver != null && approver.equals(drafter)) return "Someone other than the drafter must approve";
        if (reportDate == null) return "Give the date of the report";
        return null;
    }

    public static String withdrawProblem(String status, String reason) {
        if (!"APPROVED".equals(status)) return "Only an approved report can have its approval withdrawn";
        if (reason == null || reason.isBlank()) return "Say why the approval is being withdrawn";
        return null;
    }

    public static String issueProblem(String status, Object issuerTeamRole, LocalDate issuedOn, LocalDate reportDate, LocalDate today) {
        if (!"APPROVED".equals(status)) return "Only an approved report can be issued";
        if (issuerTeamRole == null) return "Only someone on the engagement team can issue the report";
        if (issuedOn == null) return "Give the date it was issued";
        if (issuedOn.isAfter(today)) return "The issue date cannot be in the future";
        if (reportDate != null && issuedOn.isBefore(reportDate)) return "It cannot be issued before the date of the report";
        return null;
    }
}
