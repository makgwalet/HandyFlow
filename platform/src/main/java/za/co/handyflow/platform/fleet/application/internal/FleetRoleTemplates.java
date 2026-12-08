package za.co.handyflow.platform.fleet.application.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Starting points for Fleet roles. A template is not a role: roles belong to a tenant, so the tenant creates a role through
 * the normal role screen and uses a template as its starting set of permissions, then adjusts it.
 * FLEET_MANAGE (the old all-in permission) is deliberately not used here; the narrow permissions from FLEET-04 are.
 * A narrow role also needs FLEET_READ to see the vehicles it works on.
 */
public final class FleetRoleTemplates {

    private FleetRoleTemplates() {}

    public record Template(String key, String name, String description, Set<String> permissions) {}

    /** Permission pairs that one person should not hold together. */
    public record Conflict(String a, String b, String why) {}

    private static final List<Conflict> CONFLICTS = List.of(
            new Conflict("FLEET_WORKSHOP_MANAGE", "FLEET_ADMIN",
                    "the person who raises work orders should not also approve their quotations; a person who does both can only approve up to the self-approval limit"));

    private static final Map<String, Template> ALL = new LinkedHashMap<>();

    private static void add(String key, String name, String description, String... perms) {
        ALL.put(key, new Template(key, name, description, Set.copyOf(List.of(perms))));
    }

    static {
        add("FLEET_VIEWER", "Fleet viewer",
                "Read-only access to vehicles, drivers, trips, fuel, workshop, compliance and reports. Sees only the last four characters of driver ID numbers.",
                "FLEET_READ");
        add("DRIVER", "Driver",
                "Records their own trips and fuel, does inspections and reports defects. Cannot edit vehicles or drivers, or see workshop costs.",
                "FLEET_READ", "FLEET_TRIP_RECORD", "FLEET_FUEL_RECORD", "FLEET_INSPECTION_PERFORM", "FLEET_DEFECT_MANAGE");
        add("WORKSHOP_FOREMAN", "Workshop foreman",
                "Raises and runs work orders, records quotations, manages technicians, tyres and batteries. Cannot approve quotations.",
                "FLEET_READ", "FLEET_WORKSHOP_MANAGE", "FLEET_TYRE_BATTERY_MANAGE", "FLEET_DEFECT_MANAGE");
        add("INCIDENT_OFFICER", "Incident officer",
                "Reports and manages accident cases, claims and evidence. Read-only elsewhere.",
                "FLEET_READ", "FLEET_INCIDENT_MANAGE");
        add("FLEET_CONTROLLER", "Fleet controller",
                "Day-to-day running: vehicles, drivers (full ID numbers), trips, fuel, inspections, defects, accidents, tyres and batteries. No workshop spend and no approvals.",
                "FLEET_READ", "FLEET_VEHICLE_MANAGE", "FLEET_DRIVER_MANAGE", "FLEET_TRIP_RECORD", "FLEET_FUEL_RECORD",
                "FLEET_INSPECTION_PERFORM", "FLEET_DEFECT_MANAGE", "FLEET_INCIDENT_MANAGE", "FLEET_TYRE_BATTERY_MANAGE");
        add("WORKSHOP_APPROVER", "Workshop approver",
                "Approves and rejects work-order quotations (including revised ones). FLEET_ADMIN also allows other admin actions, such as deleting drivers, and shows full driver ID numbers. Cannot raise work orders.",
                "FLEET_READ", "FLEET_ADMIN");
    }

    public static Map<String, Template> all() { return Map.copyOf(ALL); }

    public static List<Template> list() { return List.copyOf(ALL.values()); }

    public static List<Conflict> conflicts() { return CONFLICTS; }

    /** The conflicts a set of permissions would create. Empty means fine. */
    public static List<Conflict> conflictsIn(Set<String> permissions) {
        return CONFLICTS.stream().filter(c -> permissions.contains(c.a()) && permissions.contains(c.b())).toList();
    }
}
