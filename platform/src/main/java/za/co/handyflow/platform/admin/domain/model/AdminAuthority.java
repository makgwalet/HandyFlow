package za.co.handyflow.platform.admin.domain.model;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The catalogue of what HandyFlow's own staff may do in the admin portal, with its metadata. Controllers name these in {@code @PreAuthorize}.
 * <p>
 * They are deliberately NOT rows in the company {@code permissions} table: anything there can be put in a company's own role, and a
 * company must never be able to hold one of these. {@code AdminAuthorityCatalogueTest} checks that no migration adds them there, and
 * {@code AuthorityCatalogueCoverageTest} checks that every name a controller uses is in one catalogue or the other.
 * Only AdminJwtFilter grants them, from the role in a signed admin token (see {@link AdminRole}).
 */
public enum AdminAuthority {

    ADMIN_TENANT_READ("tenants", Sensitivity.SENSITIVE, "See companies, their modules, trials, diagnostics and the dashboard"),
    ADMIN_TENANT_MANAGE("tenants", Sensitivity.SENSITIVE, "Extend a trial, suspend, reactivate and onboard a company"),
    ADMIN_TENANT_IMPERSONATE("tenants", Sensitivity.SENSITIVE, "Open a support session in a company, or ask for emergency access: read-only, 60 minutes at most, seen by the customer"),
    ADMIN_EMERGENCY_APPROVE("tenants", Sensitivity.SENSITIVE, "Agree to the emergency access of someone else, and review it afterwards"),
    ADMIN_PLAN_MANAGE("plans", Sensitivity.FINANCIAL, "Change a company's modules, tier, package, limits and overrides"),
    ADMIN_BILLING_READ("billing", Sensitivity.FINANCIAL, "See revenue, overdue accounts, invoices, prices and discounts"),
    ADMIN_INVOICE_MANAGE("billing", Sensitivity.FINANCIAL, "Create, send, void and mark platform invoices paid"),
    ADMIN_DISCOUNT_MANAGE("billing", Sensitivity.FINANCIAL, "Create and end discounts"),
    ADMIN_PRICING_MANAGE("billing", Sensitivity.FINANCIAL, "Propose prices and change priced limits"),
    ADMIN_PRICING_APPROVE("billing", Sensitivity.FINANCIAL, "Approve or refuse a price that someone else proposed"),
    ADMIN_CATALOGUE_READ("catalogue", Sensitivity.NORMAL, "See the module catalogue, lookups and tax tables"),
    ADMIN_CATALOGUE_MANAGE("catalogue", Sensitivity.SENSITIVE, "Add, switch on or off and describe modules"),
    ADMIN_STATUTORY_MANAGE("catalogue", Sensitivity.SENSITIVE, "Change public holidays, tax tables, rebates and tax years"),
    ADMIN_SUPPORT_SCOPE_MANAGE("support", Sensitivity.SENSITIVE, "Choose which permissions a read-only support view carries"),
    ADMIN_SUPPORT_ACTION_EXECUTE("support", Sensitivity.SENSITIVE, "Run a support action on a company's behalf"),
    ADMIN_INBOX_USE("support", Sensitivity.SENSITIVE, "Work platform support tickets (a personal grant is also needed)"),
    ADMIN_NOTIFICATION_READ("support", Sensitivity.NORMAL, "See and clear one's own admin notifications"),
    ADMIN_STAFF_READ("staff", Sensitivity.NORMAL, "List HandyFlow staff"),
    ADMIN_STAFF_MANAGE("staff", Sensitivity.SENSITIVE, "Add and switch off staff, and reset another person's two-factor sign-in"),
    ADMIN_AUDIT_READ("staff", Sensitivity.SENSITIVE, "Read the admin audit trail"),
    ADMIN_SYSTEM_READ("system", Sensitivity.NORMAL, "See storage, encryption and row-level security status"),
    ADMIN_SYSTEM_MANAGE("system", Sensitivity.SENSITIVE, "Run storage checks and encryption jobs"),
    ADMIN_BREACH_MANAGE("privacy", Sensitivity.SENSITIVE, "Keep the breach register and tell customers about a breach"),
    ADMIN_RETENTION_MANAGE("privacy", Sensitivity.SENSITIVE, "Set retention periods, ask for a removal, and approve one that someone else asked for"),
    ADMIN_LEGAL_PUBLISH("system", Sensitivity.SENSITIVE, "Publish a new version of the terms or the privacy policy"),

    // Steps of an unfinished sign-in. No role holds them.
    ADMIN_TWO_FACTOR_PENDING("sign-in", Sensitivity.NORMAL, "Password accepted: may only set up two-factor"),
    ADMIN_PASSWORD_CHANGE_PENDING("sign-in", Sensitivity.NORMAL, "Password and code accepted: may only choose a new password");

    public enum Sensitivity { NORMAL, SENSITIVE, FINANCIAL }

    private final String area;
    private final Sensitivity sensitivity;
    private final String description;

    AdminAuthority(String area, Sensitivity sensitivity, String description) {
        this.area = area;
        this.sensitivity = sensitivity;
        this.description = description;
    }

    public String area() { return area; }
    public Sensitivity sensitivity() { return sensitivity; }
    public String description() { return description; }

    public boolean signInStep() { return this == ADMIN_TWO_FACTOR_PENDING || this == ADMIN_PASSWORD_CHANGE_PENDING; }

    public static Set<String> names() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    }
}
