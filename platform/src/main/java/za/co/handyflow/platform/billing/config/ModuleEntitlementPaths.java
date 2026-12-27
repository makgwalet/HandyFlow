package za.co.handyflow.platform.billing.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * URL prefix to module key, for every module's staff API (IAM entitlement backlog E1). A mapped module is only reported until it is switched on
 * by name in handyflow.entitlement.enforce-modules.
 *
 * Three groups:
 *  - sellable: the key has a module_catalogue row, so the check can be enforced;
 *  - report-only ({@link #REPORT_ONLY}): the module is built but has no catalogue row (projects, auditor, ap), so enforcing would lock out every tenant. These are logged but never refused until a row exists;
 *  - deliberately unmapped ({@link #SHARED_PREFIXES}): services every company needs, whatever it bought. ModuleEntitlementCoverageTest fails when a
 *    controller is in neither list.
 * Portals, public pages and webhooks under a module's prefix are left out ({@link #moduleFor}): their callers carry no staff login.
 * Supply chain is mapped to the catalogue spelling "supply_chain", the same key Agriculture's supplier endpoints now
 * guard (they used "supplychain", which no tenant holds; gap G-02, fixed).
 */
public final class ModuleEntitlementPaths {

    private static final Map<String, String> PREFIX_TO_MODULE = new LinkedHashMap<>();
    static {
        PREFIX_TO_MODULE.put("/api/v1/hr/", "hr");
        PREFIX_TO_MODULE.put("/api/v1/accounting/", "accounting");
        PREFIX_TO_MODULE.put("/api/v1/expenses/", "expenses");
        PREFIX_TO_MODULE.put("/api/v1/contracts/", "contracting");
        PREFIX_TO_MODULE.put("/api/v1/bookings/", "bookings");
        PREFIX_TO_MODULE.put("/api/v1/events/", "events");
        PREFIX_TO_MODULE.put("/api/v1/security/", "security");
        PREFIX_TO_MODULE.put("/api/v1/guard/", "security");
        PREFIX_TO_MODULE.put("/api/v1/creative/", "creative");
        PREFIX_TO_MODULE.put("/api/v1/desk/", "desk");
        PREFIX_TO_MODULE.put("/api/v1/recruiter/", "recruiter");
        PREFIX_TO_MODULE.put("/api/v1/pos/", "pos");
        PREFIX_TO_MODULE.put("/api/v1/tasks/", "tasks");
        PREFIX_TO_MODULE.put("/api/v1/marketing/", "marketing");
        PREFIX_TO_MODULE.put("/api/v1/supply-chain/", "supply_chain");
        // catalogue row exists since patch 1025 (V1513); refused only when ENTITLEMENT_ENFORCE or ENTITLEMENT_ENFORCE_MODULES says so
        PREFIX_TO_MODULE.put("/api/v1/accountant/", "accountant");
        // these controllers also ask FeatureGuard themselves (GUARDED_IN_CODE); mapping them covers the endpoints that forgot to
        PREFIX_TO_MODULE.put("/api/v1/agriculture/", "agriculture");
        PREFIX_TO_MODULE.put("/api/v1/audit-practice/", "auditpractice");
        PREFIX_TO_MODULE.put("/api/v1/booking-agency/", "bookingagency");
        PREFIX_TO_MODULE.put("/api/v1/bookkeeping/", "bookkeeping");
        PREFIX_TO_MODULE.put("/api/v1/clinic/", "clinic");
        PREFIX_TO_MODULE.put("/api/v1/collections-agency/", "collectionsagency");
        PREFIX_TO_MODULE.put("/api/v1/compliance-services/", "complianceservices");
        PREFIX_TO_MODULE.put("/api/v1/compliance/", "compliancetender");
        PREFIX_TO_MODULE.put("/api/v1/debtcollection/", "debtcollection");
        PREFIX_TO_MODULE.put("/api/v1/earthmoving/", "earthmoving");
        PREFIX_TO_MODULE.put("/api/v1/facilities/", "facilities");
        PREFIX_TO_MODULE.put("/api/v1/facilitiesmanagement/", "facilitiesmanagement");
        PREFIX_TO_MODULE.put("/api/v1/fleet/", "fleet");
        PREFIX_TO_MODULE.put("/api/v1/fuel/", "fuel");
        PREFIX_TO_MODULE.put("/api/v1/insurance/", "insurance");
        PREFIX_TO_MODULE.put("/api/v1/insurance-brokerage/", "insurancebrokerage");
        PREFIX_TO_MODULE.put("/api/v1/internal-audit/", "internal-audit");
        PREFIX_TO_MODULE.put("/api/v1/legalcompliance/", "legalcompliance");
        PREFIX_TO_MODULE.put("/api/v1/legal-practice/", "legalpractice");
        PREFIX_TO_MODULE.put("/api/v1/payroll-bureau/", "payrollbureau");
        PREFIX_TO_MODULE.put("/api/v1/property/", "property");
        PREFIX_TO_MODULE.put("/api/v1/recruitment-agency/", "recruitmentagency");
        PREFIX_TO_MODULE.put("/api/v1/training/", "training");
        PREFIX_TO_MODULE.put("/api/v1/training-provider/", "trainingprovider");
        PREFIX_TO_MODULE.put("/api/v1/warehousing/", "warehousing");
        // free core: earned by a priced module, reported until handyflow.entitlement.free-core-rule is switched on
        PREFIX_TO_MODULE.put("/api/v1/crm/", "crm");
        PREFIX_TO_MODULE.put("/api/v1/invoicing/", "invoicing");
        PREFIX_TO_MODULE.put("/api/v1/catalogue/", "catalogue");
        // one address, many owners: each kind counts as its own module
        PREFIX_TO_MODULE.put("/api/v1/lookups/customers/", "crm");
        PREFIX_TO_MODULE.put("/api/v1/lookups/suppliers/", "supply_chain");
        PREFIX_TO_MODULE.put("/api/v1/lookups/employees/", "hr");
        PREFIX_TO_MODULE.put("/api/v1/lookups/products/", "catalogue");
        PREFIX_TO_MODULE.put("/api/v1/lookups/vehicles/", "fleet");
        PREFIX_TO_MODULE.put("/api/v1/lookups/accounts/", "accounting");
        PREFIX_TO_MODULE.put("/api/v1/lookups/patients/", "clinic");
        // no catalogue row yet: report only (see REPORT_ONLY)
        PREFIX_TO_MODULE.put("/api/v1/projects/", "projects");
        PREFIX_TO_MODULE.put("/api/v1/project-client/", "projects");
        PREFIX_TO_MODULE.put("/api/v1/pm/", "projects");
        PREFIX_TO_MODULE.put("/api/v1/auditors/", "auditor");
        PREFIX_TO_MODULE.put("/api/v1/ap/", "ap");
    }

    /** Never needs a module: signing in, billing, platform services, people outside the company, and HandyFlow staff. */
    static final List<String> SHARED_PREFIXES = List.of(
            "/api/v1/auth/", "/api/v1/onboarding/", "/api/v1/legal/", "/api/v1/people/", "/api/v1/workers/", "/api/v1/worker/", "/api/v1/devices/", "/api/v1/sync/", "/api/v1/settings/", "/api/v1/lookups/", "/api/v1/home/", "/api/v1/measures/", "/api/v1/privacy/", "/api/v1/identity/", "/api/v1/me/", "/api/v1/billing/", "/api/v1/usage/", "/api/v1/organisation/",
            "/api/v1/approvals/", "/api/v1/audit-trail/", "/api/v1/capture/", "/api/v1/control-exceptions/", "/api/v1/evidence/", "/api/v1/records/",
            "/api/v1/notifications/", "/api/v1/secure-access/", "/api/v1/bank-accounts/", "/api/v1/platform/",
            "/api/v1/admin/", "/api/v1/dev/", "/api/v1/public/", "/api/public/",
            "/api/v1/portal/", "/api/v1/auditor/portal/", "/api/v1/supplier/portal/", "/api/v1/sign/", "/api/v1/negotiate/");

    /** /api/v1/{module}/portal, /public and /webhooks, and the pages opened from an emailed link. */
    private static final Pattern EXTERNAL = Pattern.compile("^/api/v1/([^/]+/(portal|public|webhooks)/|creative/approve/|events/payments/webhook/).*");

    /** Built modules with no module_catalogue row: reported, never enforced. */
    public static final Set<String> REPORT_ONLY = Set.of("projects", "auditor", "ap");

    /** Modules whose own controllers call FeatureGuard.requireModule, so they already refuse a company without the module, whatever the switches say. */
    static final Set<String> GUARDED_IN_CODE = Set.of("agriculture", "auditpractice", "bookingagency", "bookings", "bookkeeping", "clinic",
            "collectionsagency", "complianceservices", "compliancetender", "creative", "debtcollection", "earthmoving", "facilities", "facilitiesmanagement",
            "fleet", "fuel", "insurance", "insurancebrokerage", "internal-audit", "legalcompliance", "legalpractice", "payrollbureau", "property",
            "recruitmentagency", "security", "training", "trainingprovider", "warehousing");

    /** True when a refusal may be enforced for this key. */
    public static boolean enforceable(String moduleKey) {
        return moduleKey != null && !REPORT_ONLY.contains(moduleKey);
    }

    private ModuleEntitlementPaths() {}

    /** Every module key that has a path. */
    public static Set<String> modules() { return new TreeSet<>(PREFIX_TO_MODULE.values()); }

    /** Module key a request path needs, if the path is covered. Matches the prefix itself or anything below it. */
    public static Optional<String> moduleFor(String path) {
        if (path == null) return Optional.empty();
        String p = path.endsWith("/") ? path : path + "/";
        if (EXTERNAL.matcher(p).matches()) return Optional.empty();
        return PREFIX_TO_MODULE.entrySet().stream()
                .filter(e -> p.startsWith(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    /** True for a path that never needs a module. */
    static boolean shared(String path) {
        String p = path.endsWith("/") ? path : path + "/";
        return EXTERNAL.matcher(p).matches() || SHARED_PREFIXES.stream().anyMatch(p::startsWith);
    }
}
