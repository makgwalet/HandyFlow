package za.co.handyflow.platform.property.domain.model;

import java.util.Collection;
import java.util.UUID;

/** Pure rules for the staff property scope. An empty scope means the user sees everything. */
public final class PropertyScopeRules {
    private PropertyScopeRules() {}

    /** True when the user may see this property. A null or empty scope list means no restriction. */
    public static boolean allows(Collection<UUID> scope, UUID propertyId) {
        if (scope == null || scope.isEmpty()) return true;
        return propertyId != null && scope.contains(propertyId);
    }

    /** "?, ?, ?" for an SQL IN list. At least one placeholder, so an empty list never produces invalid SQL. */
    public static String placeholders(int n) {
        return "?" + ", ?".repeat(Math.max(0, n - 1));
    }
}
