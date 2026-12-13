package za.co.handyflow.platform.projects.application.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starting points for Projects roles. A template is not a role: roles belong to a company, so the company creates a role on the normal
 * role screen and uses a template as its first set of permissions, then adjusts it. Seeing money is PM_COST_READ, separate from PM_READ.
 * Every role needs PM_READ to see projects at all.
 */
public final class ProjectRoleTemplates {
    private ProjectRoleTemplates() {}

    public record Template(String key, String name, String description, Set<String> permissions) {}
    public record Conflict(String a, String b, String why) {}

    private static final List<Conflict> CONFLICTS = List.of(
            new Conflict("PM_WRITE", "PM_APPROVE",
                    "the person who enters time and change orders should not also approve them, unless the company accepts self-approval"));

    private static final Map<String, Template> ALL = new LinkedHashMap<>();

    private static void add(String key, String name, String description, String... perms) {
        ALL.put(key, new Template(key, name, description, Set.copyOf(List.of(perms))));
    }

    static {
        add("PROJECT_VIEWER", "Project viewer",
                "Reads projects, tasks, diaries, snags and reports. No money, no changes.",
                "PM_READ");
        add("SITE_SUPERVISOR", "Site supervisor",
                "Runs the site: tasks, diaries, snags, RFIs, issues and time. Cannot see budgets, rates or costs.",
                "PM_READ", "PM_WRITE");
        add("PROJECT_MANAGER", "Project manager",
                "Plans and runs projects, including budgets and costs. Cannot approve time or change orders.",
                "PM_READ", "PM_WRITE", "PM_COST_READ");
        add("COST_CONTROLLER", "Cost controller",
                "Maintains budgets, cost lines and change-order pricing, and sees margins. Reads the rest.",
                "PM_READ", "PM_WRITE", "PM_COST_READ");
        add("PROJECT_APPROVER", "Project approver",
                "Approves time and change orders, and sees the cost behind them. Cannot enter them.",
                "PM_READ", "PM_APPROVE", "PM_COST_READ");
        add("PROJECT_ADMIN", "Projects administrator",
                "Everything, including the visibility setting and the plan screen.",
                "PM_READ", "PM_WRITE", "PM_APPROVE", "PM_ADMIN", "PM_COST_READ");
    }

    public static List<Template> list() { return List.copyOf(ALL.values()); }
    public static List<Conflict> conflicts() { return CONFLICTS; }
    public static List<Conflict> conflictsIn(Set<String> permissions) {
        return CONFLICTS.stream().filter(c -> permissions.contains(c.a()) && permissions.contains(c.b())).toList();
    }
}
