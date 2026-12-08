package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who may see an engagement once entity scoping is on. Pure.
 * An engagement is visible when every line of its scope (a legal entity, and perhaps one business unit of it) is covered by one of the person's assignments.
 * An assignment covers its own level and the levels beneath it: an organisation covers its entities, an entity covers the whole entity, a business unit covers only that unit.
 * A tenant-wide audit role covers nothing here; only the exempt authorities see across entities.
 */
public final class EntityAccessRules {
    private EntityAccessRules() {}

    public record Line(UUID entityId, UUID unitId) {}
    public record Grant(String scopeType, UUID scopeId) {}

    /** Holders of these are not limited by entity scoping. */
    public static final Set<String> EXEMPT = Set.of("AUDIT_ADMIN", "AUDIT_HEAD_APPROVE", "AUDIT_CROSS_ENTITY_READ");

    public static boolean exempt(Collection<String> authorities) {
        return authorities != null && authorities.stream().anyMatch(EXEMPT::contains);
    }

    public static boolean covered(Line line, List<Grant> grants, Map<UUID, UUID> entityOrganisation) {
        for (Grant g : grants) {
            if (g.scopeType() == null || g.scopeId() == null) continue;
            switch (g.scopeType()) {
                case "ORGANISATION" -> { if (g.scopeId().equals(entityOrganisation.get(line.entityId()))) return true; }
                case "LEGAL_ENTITY" -> { if (g.scopeId().equals(line.entityId())) return true; }
                case "BUSINESS_UNIT" -> { if (line.unitId() != null && g.scopeId().equals(line.unitId())) return true; }
                default -> { }
            }
        }
        return false;
    }

    /** With the switch off, for exempt people, and for an engagement with no scope list, the answer is yes; otherwise every line must be covered. */
    public static boolean mayView(boolean switchOn, boolean exempt, List<Line> scope, List<Grant> grants, Map<UUID, UUID> entityOrganisation) {
        if (!switchOn || exempt || scope == null || scope.isEmpty()) return true;
        return scope.stream().allMatch(l -> covered(l, grants, entityOrganisation));
    }
}
