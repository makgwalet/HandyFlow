package za.co.handyflow.platform.organisation.application.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for the shared entity model. No database, no Spring.
 * Identifiers are country-aware: a registration number only means something together with the country that issued it,
 * and nothing here assumes any one country's format.
 */
final class EntityRules {
    private EntityRules() {}

    static final Set<String> ENTITY_TYPES = Set.of("COMPANY", "PARTNERSHIP", "TRUST", "SOLE_PROPRIETOR", "BRANCH", "JOINT_VENTURE", "NON_PROFIT", "PUBLIC_BODY", "OTHER");
    static final Set<String> ENTITY_STATUSES = Set.of("ACTIVE", "DORMANT", "DISSOLVED", "SOLD");
    static final Set<String> ENTITY_RELATIONSHIPS = Set.of("SUBSIDIARY_OF", "BRANCH_OF", "JOINT_VENTURE_WITH", "ASSOCIATE_OF", "SHAREHOLDER_OF", "OTHER");
    static final Set<String> ORG_RELATIONSHIPS = Set.of("AFFILIATE", "MANAGED", "ASSOCIATE", "JOINT_VENTURE", "OTHER");
    static final Set<String> SCOPE_TYPES = Set.of("ORGANISATION", "LEGAL_ENTITY", "BUSINESS_UNIT");

    record TaxRef(String country, String type, String reference) {}

    /** Two-letter country code in upper case, or null when none was given. Throws for anything that is not two letters. */
    static String country(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String c = raw.trim().toUpperCase();
        if (!c.matches("[A-Z]{2}")) throw new IllegalArgumentException("Country must be a two-letter code such as ZA, GB or KE.");
        return c;
    }

    /** Registration numbers are kept as typed, trimmed; only blank becomes null. They are compared case-insensitively. */
    static String registrationNumber(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    static List<String> validateEntity(String legalName, String entityType, String registrationCountry, String registrationNumber,
                                       LocalDate incorporation, LocalDate from, LocalDate to, List<TaxRef> taxRefs) {
        List<String> p = new ArrayList<>();
        if (legalName == null || legalName.isBlank()) p.add("A legal name is needed.");
        else if (legalName.length() > 255) p.add("The legal name is too long.");
        if (entityType == null || !ENTITY_TYPES.contains(entityType)) p.add("Entity type must be one of " + String.join(", ", ENTITY_TYPES.stream().sorted().toList()) + ".");
        try { country(registrationCountry); } catch (IllegalArgumentException e) { p.add(e.getMessage()); }
        if (registrationNumber != null && !registrationNumber.isBlank() && (registrationCountry == null || registrationCountry.isBlank()))
            p.add("A registration number needs the country that issued it.");
        if (to != null && from != null && to.isBefore(from)) p.add("The end date is before the start date.");
        if (incorporation != null && from != null && from.isBefore(incorporation)) p.add("The start date is before the incorporation date.");
        if (taxRefs != null) for (TaxRef t : taxRefs) {
            if (t.reference() == null || t.reference().isBlank()) p.add("A tax reference is empty.");
            if (t.type() == null || t.type().isBlank()) p.add("A tax reference needs a type, for example VAT or income tax.");
            try { if (country(t.country()) == null) p.add("A tax reference needs its country."); } catch (IllegalArgumentException e) { p.add(e.getMessage()); }
        }
        return p;
    }

    /** Moves allowed between statuses. Dissolved and sold are final; the history keeps the reason for each move. */
    static boolean statusMoveAllowed(String from, String to) {
        if (from == null || to == null || from.equals(to) || !ENTITY_STATUSES.contains(to)) return false;
        return switch (from) {
            case "ACTIVE" -> true;
            case "DORMANT" -> true;
            default -> false;
        };
    }

    /** Would pointing {@code entity} at {@code newParent} make a loop? {@code parentOf} maps each entity to its current parent. */
    static boolean wouldLoop(UUID entity, UUID newParent, Map<UUID, UUID> parentOf) {
        if (newParent == null) return false;
        Set<UUID> seen = new HashSet<>();
        UUID cur = newParent;
        while (cur != null) {
            if (cur.equals(entity)) return true;
            if (!seen.add(cur)) return true; // an existing loop above the parent is also refused
            cur = parentOf.get(cur);
        }
        return false;
    }

    static List<String> validateRelationship(String type, UUID from, UUID to, java.math.BigDecimal percent, LocalDate effFrom, LocalDate effTo) {
        List<String> p = new ArrayList<>();
        if (type == null || !ENTITY_RELATIONSHIPS.contains(type)) p.add("Relationship type is not one of the allowed types.");
        if (from == null || to == null) p.add("Both entities are needed.");
        else if (from.equals(to)) p.add("An entity cannot be related to itself.");
        if (percent != null && (percent.signum() < 0 || percent.compareTo(java.math.BigDecimal.valueOf(100)) > 0)) p.add("Ownership must be between 0 and 100 percent.");
        if (effTo != null && effFrom != null && effTo.isBefore(effFrom)) p.add("The end date is before the start date.");
        return p;
    }

    static boolean activeOn(LocalDate from, LocalDate to, LocalDate day) {
        return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
    }

    /**
     * Does an assignment cover a target? An assignment at a level covers that level and the ones beneath it, never above or beside.
     * The target is described by its own chain: organisation, legal entity (may be null for an organisation-level target), business unit (may be null).
     * A tenant-wide role gives nothing here: seeing every entity needs an organisation-level assignment.
     */
    static boolean covers(String scopeType, UUID scopeId, UUID targetOrg, UUID targetEntity, UUID targetUnit) {
        if (scopeType == null || scopeId == null) return false;
        return switch (scopeType) {
            case "ORGANISATION" -> scopeId.equals(targetOrg);
            case "LEGAL_ENTITY" -> targetEntity != null && scopeId.equals(targetEntity);
            case "BUSINESS_UNIT" -> targetUnit != null && scopeId.equals(targetUnit);
            default -> false;
        };
    }
}
