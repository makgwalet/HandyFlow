package za.co.handyflow.platform.projects.application.internal;

/**
 * Whether a tenant's projects are visible only to the people on them.
 * A tenant that has chosen (or been migrated to a choice) keeps it; a tenant with no
 * row yet is a new tenant and gets the safe default, which is restricted.
 */
public final class ProjectRestrictionRules {
    private ProjectRestrictionRules() {}

    public static boolean resolve(Boolean tenantSetting, boolean defaultForNewTenants) {
        return tenantSetting != null ? tenantSetting : defaultForNewTenants;
    }
}
