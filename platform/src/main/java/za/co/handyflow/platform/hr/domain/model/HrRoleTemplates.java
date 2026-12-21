package za.co.handyflow.platform.hr.domain.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Starting roles for HR and payroll. A template is only a list of permissions: nothing is created for a company until someone there chooses
 * to add it, and then it becomes an ordinary role of its own that the company can rename, edit or delete. Nobody is given the role.
 * The permissions are the separate HR and payroll ones, so pay, personal data and approval stay with the people who need them.
 */
public final class HrRoleTemplates {
    private HrRoleTemplates() {}

    public record Template(String key, String name, String description, Set<String> permissions) {}
    public record Conflict(String a, String b, String why) {}

    private static final List<Conflict> CONFLICTS = List.of(
            new Conflict("PAYROLL_PREPARE", "PAYROLL_APPROVE", "the person who calculates a pay run should not also approve it"),
            new Conflict("PAYROLL_PREPARE", "PAYROLL_FINALISE", "the person who calculates a pay run should not also finalise it"),
            new Conflict("HR_COMPENSATION_MANAGE", "HR_COMPENSATION_APPROVE", "the person who asks for a pay change should not also decide on it"));

    private static final Map<String, Template> ALL = new LinkedHashMap<>();

    private static void add(String key, String name, String description, String... perms) {
        ALL.put(key, new Template(key, name, description, Set.of(perms)));
    }

    static {
        add("hr.team-lead", "HR team lead",
                "Sees the people in their own team, approves their leave and overtime. A line manager already sees their direct reports without any role; "
                        + "this adds the team below them and overtime approval.",
                "HR_TEAM_READ", "LEAVE_APPROVE", "HR_OVERTIME_APPROVE");
        add("hr.officer", "HR officer",
                "Keeps the employee register, onboarding, letters and leave. Cannot see pay or personal identity data.",
                "HR_READ", "HR_MANAGE", "HR_ONBOARDING_MANAGE", "HR_LETTER_READ", "HR_LETTER_ISSUE", "HR_ATTENDANCE_MANAGE", "LEAVE_APPROVE");
        add("hr.manager", "HR manager",
                "Everything an HR officer does, plus personal identity data, employee relations, performance, reports and leave adjustments. Cannot see pay.",
                "HR_READ", "HR_MANAGE", "HR_SENSITIVE_READ", "HR_ER_READ", "HR_ER_MANAGE", "HR_ER_DECIDE", "HR_PERF_READ", "HR_PERF_MANAGE",
                "HR_REPORT_READ", "HR_ONBOARDING_MANAGE", "HR_LETTER_READ", "HR_LETTER_ISSUE", "HR_LETTER_MANAGE", "HR_ATTENDANCE_MANAGE",
                "HR_OVERTIME_APPROVE", "LEAVE_APPROVE", "LEAVE_ADJUST");
        add("payroll.preparer", "Payroll preparer",
                "Calculates pay runs and sees pay. Cannot approve or finalise them.",
                "PAYROLL_READ", "PAYROLL_PREPARE", "HR_COMPENSATION_READ");
        add("payroll.approver", "Payroll approver",
                "Reviews and approves calculated pay runs. Cannot calculate or finalise them.",
                "PAYROLL_READ", "PAYROLL_APPROVE", "HR_COMPENSATION_READ");
        add("payroll.finaliser", "Payroll finaliser",
                "Finalises approved pay runs and produces the bank file, SARS files and tax certificates. Cannot calculate or approve.",
                "PAYROLL_READ", "PAYROLL_FINALISE", "PAYROLL_STATUTORY_EXPORT", "PAYROLL_BANK_FILE_GENERATE", "PAYROLL_CERTIFICATE_ISSUE");
    }

    public static List<Template> list() { return List.copyOf(ALL.values()); }
    public static Optional<Template> byKey(String key) { return Optional.ofNullable(key).map(ALL::get); }
    public static List<Conflict> conflicts() { return CONFLICTS; }

    /** The pairs in this set that one person should not hold together. */
    public static List<Conflict> conflictsIn(Set<String> permissions) {
        return CONFLICTS.stream().filter(c -> permissions.contains(c.a()) && permissions.contains(c.b())).toList();
    }
}
