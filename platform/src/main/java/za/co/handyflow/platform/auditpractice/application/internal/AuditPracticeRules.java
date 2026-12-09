package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Rules for the audit firm's register. Pure, so they are tested without Spring or a database. */
public final class AuditPracticeRules {

    private AuditPracticeRules() {}

    /** The firm roles, as named in the product plan. A person may hold several. */
    public static final List<String> ROLES = List.of(
            "FIRM_OWNER", "FIRM_ADMINISTRATOR", "MANAGING_PARTNER", "QUALITY_MANAGEMENT_PARTNER", "ENGAGEMENT_PARTNER",
            "ENGAGEMENT_MANAGER", "AUDIT_SUPERVISOR", "SENIOR_AUDITOR", "AUDIT_ASSOCIATE", "INDEPENDENT_REVIEWER",
            "TECHNICAL_SPECIALIST", "IT_AUDIT_SPECIALIST", "TAX_SPECIALIST", "DATA_ANALYST", "ENGAGEMENT_ADMINISTRATOR",
            "READ_ONLY_INSPECTOR");

    public static final List<String> ENTITY_TYPES = List.of("COMPANY", "TRUST", "NPO", "PARTNERSHIP", "SOLE_PROPRIETOR", "OTHER");

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public static String nameProblem(String what, String name, int max) {
        if (name == null || name.isBlank()) return "Give the " + what + " a name";
        if (name.trim().length() > max) return "The " + what + " name can be at most " + max + " characters";
        return null;
    }

    public static String roleProblem(String role) {
        return role != null && ROLES.contains(role) ? null : "Role must be one of " + String.join(", ", ROLES);
    }

    public static String entityTypeProblem(String type) {
        return type != null && ENTITY_TYPES.contains(type) ? null : "Entity type must be one of " + String.join(", ", ENTITY_TYPES);
    }

    /** Blank is allowed (an optional email); otherwise it must look like an address. */
    public static String emailProblem(String email) {
        if (email == null || email.isBlank()) return null;
        return EMAIL.matcher(email.trim()).matches() ? null : "That email address does not look right";
    }

    public static String currencyProblem(String currency) {
        return currency != null && currency.matches("[A-Z]{3}") ? null : "Currency must be a three-letter code such as ZAR";
    }

    /**
     * Whether an entity may be placed under a parent in a group structure: the parent must be a different entity and must not itself be
     * (directly or further up) a child of this entity, or the group would loop. {@code parentOf} maps each entity of the client to its parent.
     */
    public static String parentProblem(UUID entityId, UUID newParentId, Map<UUID, UUID> parentOf) {
        if (newParentId == null) return null;
        if (!parentOf.containsKey(newParentId)) return "The parent must be another entity of the same client";
        if (newParentId.equals(entityId)) return "An entity cannot be its own parent";
        UUID up = newParentId;
        int guard = 0;
        while (up != null && guard++ < 1000) {
            if (up.equals(entityId)) return "That would make the group structure loop";
            up = parentOf.get(up);
        }
        return null;
    }
}
