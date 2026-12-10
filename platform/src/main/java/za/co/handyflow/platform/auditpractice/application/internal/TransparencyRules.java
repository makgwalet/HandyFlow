package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

/** Rules for the firm's own transparency report: the firm writes it, a firm leader other than the drafter approves it, publishing records the date. */
public final class TransparencyRules {
    private TransparencyRules() {}

    public static final Set<String> APPROVER_ROLES = Set.of("FIRM_OWNER", "MANAGING_PARTNER", "QUALITY_MANAGEMENT_PARTNER");

    public static String bodyProblem(String period, String body) {
        if (period == null || period.isBlank()) return "Say which period the report covers";
        if (period.trim().length() > 100) return "The period is too long (100 characters at most)";
        if (body == null || body.isBlank()) return "Write the report";
        if (body.length() > 200_000) return "The report is too long (200 000 characters at most)";
        return null;
    }

    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "An approved report cannot be changed; withdraw the approval or write a new version";
    }

    public static String approveProblem(String status, Object drafter, Object approver, Collection<String> approverFirmRoles) {
        if (!"DRAFT".equals(status)) return "Only a draft can be approved";
        if (approverFirmRoles == null || approverFirmRoles.stream().noneMatch(APPROVER_ROLES::contains)) return "Only the firm owner, a managing partner or the quality management partner can approve it";
        if (approver != null && approver.equals(drafter)) return "Someone other than the drafter must approve";
        return null;
    }

    public static String withdrawProblem(String status, String reason) {
        if (!"APPROVED".equals(status)) return "Only an approved report can have its approval withdrawn";
        if (reason == null || reason.isBlank()) return "Say why the approval is being withdrawn";
        return null;
    }

    public static String publishProblem(String status, LocalDate on, LocalDate today) {
        if (!"APPROVED".equals(status)) return "Only an approved report can be published";
        if (on == null) return "Give the date it was published";
        if (on.isAfter(today)) return "The date cannot be in the future";
        return null;
    }
}
