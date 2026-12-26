package za.co.handyflow.platform.agriculture.application.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starting points for Agriculture roles. A template is not a role: roles belong to a tenant, so the tenant creates a role through the
 * normal role screen, picks a template as its starting set of permissions, then adjusts it. Nothing here is applied to anyone.
 *
 * Some screens need a permission from another module as well (invoices, supply chain, fleet); those are named in the description,
 * not in the set, because the tenant decides who gets them.
 */
public final class AgricultureRoleTemplates {

    private AgricultureRoleTemplates() {}

    public record Template(String key, String name, String description, Set<String> permissions) {}

    private static final Map<String, Template> ALL = new LinkedHashMap<>();

    private static void add(String key, String name, String description, String... perms) {
        ALL.put(key, new Template(key, name, description, Set.copyOf(List.of(perms))));
    }

    static {
        add("AG_VIEWER", "Agriculture viewer",
                "Read-only access to farms, livestock, crops, stock and the calendar. No cost or sales figures.",
                "AGRICULTURE_READ");
        add("FIELD_WORKER", "Field worker",
                "Records weights, treatments, deaths, plantings, input applications, scouting and harvests from the field. Cannot edit or correct records, set up the farm, or see costs and sales.",
                "AGRICULTURE_READ", "AGRICULTURE_CAPTURE");
        add("LIVESTOCK_MANAGER", "Livestock manager",
                "Manages animals, groups and their records, including recording. Read-only elsewhere.",
                "AGRICULTURE_READ", "AGRICULTURE_LIVESTOCK_MANAGE");
        add("CROP_MANAGER", "Crop manager",
                "Manages crop cycles and their records, including recording. Read-only elsewhere.",
                "AGRICULTURE_READ", "AGRICULTURE_CROP_MANAGE");
        add("STOREKEEPER", "Storekeeper",
                "Manages stock items and stock movements. Read-only elsewhere.",
                "AGRICULTURE_READ", "AGRICULTURE_INVENTORY_MANAGE");
        add("COMPLIANCE_OFFICER", "Compliance officer",
                "Manages compliance records. Read-only elsewhere.",
                "AGRICULTURE_READ", "AGRICULTURE_COMPLIANCE_MANAGE");
        add("FARM_MANAGER", "Farm manager",
                "Everything AGRICULTURE_MANAGE allowed before the split: livestock, crops, farm set-up, stock and compliance. No cost or sales figures, no deletes, no farm access. The supplier picker also needs SCM_READ.",
                "AGRICULTURE_READ", "AGRICULTURE_MANAGE", "AGRICULTURE_LIVESTOCK_MANAGE", "AGRICULTURE_CROP_MANAGE",
                "AGRICULTURE_FARM_SETUP_MANAGE", "AGRICULTURE_INVENTORY_MANAGE", "AGRICULTURE_COMPLIANCE_MANAGE");
        add("FARM_ACCOUNTS", "Farm accounts",
                "Cost ledger, labour costing, sales allocation and profitability. Read-only elsewhere. Sales and profitability screens also need INVOICE_READ; equipment and fuel need FLEET_READ and FUEL_MARGIN_READ; suppliers need SCM_READ.",
                "AGRICULTURE_READ", "AGRICULTURE_FINANCE", "AGRICULTURE_COST_MANAGE", "AGRICULTURE_SALES_MANAGE");
        add("JOB_WORKER", "Job card worker",
                "Sees the job cards given to them, starts them, ticks the checklist, adds hours and photos and hands them in. Cannot create or approve cards, and cannot see another worker's cards.",
                "AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE");
        add("JOB_SUPERVISOR", "Job card supervisor",
                "Creates and gives out job cards, approves handed-in cards or sends them back, and sees every card on the farms the person may use. The person who did the work cannot approve it.",
                "AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE", "AGRICULTURE_TASK_EXECUTE");
        add("BUDGET_PLANNER", "Season budget planner",
                "Writes season budgets and revises them, and sees them next to what actually happened. Also needs the Invoicing right to read invoices to open a budget, because the actuals include revenue. Cannot approve a budget they wrote themselves.",
                "AGRICULTURE_READ", "AGRICULTURE_FINANCE", "AGRICULTURE_BUDGET_MANAGE");
        add("AG_ADMIN", "Agriculture owner",
                "Deletes records and decides which farms each person may use. Add a farm manager and farm accounts template to this role if the owner also works in the screens.",
                "AGRICULTURE_READ", "AGRICULTURE_ADMIN");
    }

    public static Map<String, Template> all() { return Map.copyOf(ALL); }

    public static List<Template> list() { return List.copyOf(ALL.values()); }
}
