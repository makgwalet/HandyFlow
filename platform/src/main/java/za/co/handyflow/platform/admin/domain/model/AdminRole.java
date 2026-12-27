package za.co.handyflow.platform.admin.domain.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import static za.co.handyflow.platform.admin.domain.model.AdminAuthority.*;

/** The staff roles allowed by the CHECK on admin_users.role (V42, V1537) and what each may do. A role that is not listed may do nothing. */
public enum AdminRole {

    /** The platform owner. */
    SUPERADMIN(everythingARoleMayHold()),
    /** Reads company details and opens a read-only view. Never prices, plans or invoices. */
    SUPPORT(EnumSet.of(ADMIN_TENANT_READ, ADMIN_TENANT_IMPERSONATE, ADMIN_CATALOGUE_READ, ADMIN_INBOX_USE, ADMIN_STAFF_READ, ADMIN_NOTIFICATION_READ)),
    /** Invoices and discounts. Never prices, plans or a view inside a company. */
    FINANCE(EnumSet.of(ADMIN_TENANT_READ, ADMIN_BILLING_READ, ADMIN_INVOICE_MANAGE, ADMIN_DISCOUNT_MANAGE, ADMIN_CATALOGUE_READ, ADMIN_NOTIFICATION_READ)),
    /** Proposes prices and changes plans and discounts. Never approves a price, not even another person's, and never looks inside a company. */
    COMMERCIAL(EnumSet.of(ADMIN_TENANT_READ, ADMIN_BILLING_READ, ADMIN_CATALOGUE_READ, ADMIN_PRICING_MANAGE, ADMIN_PLAN_MANAGE, ADMIN_DISCOUNT_MANAGE, ADMIN_NOTIFICATION_READ)),
    /** Audit, incidents, breaches and support sessions. Never billing. */
    SECURITY(EnumSet.of(ADMIN_TENANT_READ, ADMIN_CATALOGUE_READ, ADMIN_AUDIT_READ, ADMIN_SYSTEM_READ, ADMIN_STAFF_READ, ADMIN_EMERGENCY_APPROVE, ADMIN_BREACH_MANAGE, ADMIN_NOTIFICATION_READ)),
    READ_ONLY(EnumSet.of(ADMIN_TENANT_READ, ADMIN_BILLING_READ, ADMIN_CATALOGUE_READ, ADMIN_AUDIT_READ, ADMIN_SYSTEM_READ, ADMIN_NOTIFICATION_READ));

    private final Set<AdminAuthority> authorities;

    AdminRole(Set<AdminAuthority> authorities) { this.authorities = Collections.unmodifiableSet(authorities); }

    public Set<AdminAuthority> authorities() { return authorities; }

    public static Set<AdminAuthority> authoritiesOf(String role) {
        for (AdminRole r : values()) if (r.name().equals(role)) return r.authorities;
        return Set.of();
    }

    private static Set<AdminAuthority> everythingARoleMayHold() {
        EnumSet<AdminAuthority> all = EnumSet.allOf(AdminAuthority.class);
        all.removeIf(AdminAuthority::signInStep);
        return all;
    }
}
