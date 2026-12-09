package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pure rules for linking audit work to legal entities and business units. */
public final class EntityScopeRules {
    private EntityScopeRules() {}

    public record Pick(UUID legalEntityId, UUID businessUnitId) {}

    public static final Set<String> UNIVERSE_MODES = Set.of("ASSIGNED", "GROUP_WIDE", "UNASSIGNED");

    /** Drops repeats, keeping the first of each (entity, unit) pair. */
    public static List<Pick> distinct(List<Pick> picks) {
        return new ArrayList<>(new LinkedHashSet<>(picks == null ? List.<Pick>of() : picks));
    }

    /**
     * What is wrong with a list of picks, or an empty list. {@code unitEntity} maps each known business unit to the legal entity it belongs to;
     * a unit that is not in the map is unknown to this business. {@code knownEntities} are the legal entities this business has.
     */
    public static List<String> problems(List<Pick> picks, Set<UUID> knownEntities, Map<UUID, UUID> unitEntity) {
        List<String> p = new ArrayList<>();
        for (Pick x : picks) {
            if (x.legalEntityId() == null) { p.add("Every line needs a legal entity."); continue; }
            if (!knownEntities.contains(x.legalEntityId())) p.add("A legal entity in the list is not one of this business's entities.");
            if (x.businessUnitId() != null) {
                UUID owner = unitEntity.get(x.businessUnitId());
                if (owner == null) p.add("A business unit in the list is not one of this business's units.");
                else if (!owner.equals(x.legalEntityId())) p.add("A business unit in the list belongs to a different legal entity.");
            }
        }
        return p.stream().distinct().toList();
    }

    /** What a universe item's mode and links say together; ASSIGNED needs at least one link, the others must have none. */
    public static String modeProblem(String mode, int links) {
        if (mode == null || !UNIVERSE_MODES.contains(mode)) return "Choose ASSIGNED, GROUP_WIDE or UNASSIGNED.";
        if ("ASSIGNED".equals(mode) && links == 0) return "Pick at least one legal entity, or mark the item group-wide.";
        if (!"ASSIGNED".equals(mode) && links > 0) return "An item that is " + mode.toLowerCase().replace('_', '-') + " cannot also list entities.";
        return null;
    }

    /** Scope may be changed until the engagement is closed. */
    public static String engagementProblem(String status) {
        return "CLOSED".equals(status) ? "The scope of a closed engagement cannot be changed." : null;
    }

    /** The line shown for an engagement: how many entities and units it covers, or that it has no scope yet. */
    public static String scopeLine(int entities, int units) {
        if (entities == 0) return "No legal entity in scope yet.";
        return entities + (entities == 1 ? " legal entity" : " legal entities") + (units > 0 ? ", " + units + (units == 1 ? " business unit" : " business units") : "") + " in scope.";
    }

    /**
     * May work be tagged with this entity (and unit)? Only when it sits inside the engagement's scope: the entity must be one of its lines, and a unit must be
     * either named by a line or sit under a line that takes the whole entity. An engagement with no scope list takes no tags.
     */
    public static boolean withinScope(Pick tag, List<Pick> scope) {
        if (tag == null || tag.legalEntityId() == null || scope == null) return false;
        for (Pick line : scope) {
            if (!tag.legalEntityId().equals(line.legalEntityId())) continue;
            if (tag.businessUnitId() == null) return true;                       // the entity is in scope
            if (line.businessUnitId() == null || tag.businessUnitId().equals(line.businessUnitId())) return true;
        }
        return false;
    }

    /** What is wrong with tagging, or null: the engagement must have a scope and the tag must be inside it. */
    public static String tagProblem(Pick tag, List<Pick> scope) {
        if (tag == null) return null; // clearing a tag is always allowed
        if (scope == null || scope.isEmpty()) return "Set the engagement's scope first; work can only be tagged with an entity that is in it.";
        return withinScope(tag, scope) ? null : "That legal entity or business unit is not in the engagement's scope.";
    }

    /** How many already-tagged items would fall outside the scope if it became {@code newScope}. */
    public static int stranded(List<Pick> tags, List<Pick> newScope) {
        int n = 0;
        for (Pick t : tags) if (!withinScope(t, newScope)) n++;
        return n;
    }
}
