package za.co.handyflow.platform.shared;

import java.util.Arrays;
import java.util.Optional;

/**
 * Every portal that people sign in to with a {@link PortalUser} login, so that "forgot password" can name the portal and lead back to it.
 * The keys are the same as in {@code handyflow-web/src/pages/portal/doors.ts}; PortalDoorsMatchTheWebTest compares the two.
 * Portals opened with a private link and no password (project view link, site portal, broker link and so on) are not here.
 */
public enum PortalDoor {
    ACCOUNTANT("accountant", "Accounting client portal", 8),
    AUDITOR("auditor", "Auditor portal", 8),
    BOOKING_AGENCY("booking-agency", "Booking agency client portal", 8),
    BOOKKEEPING("bookkeeping", "Bookkeeping client portal", 8),
    COLLECTIONS("collections-agency", "Collections client portal", 8),
    COMPLIANCE("compliance-services", "Compliance client portal", 8),
    FACILITIES("facilities", "Facilities client portal", 8),
    FUEL("fuel", "Fuel account portal", 8),
    HR_EMPLOYEE("employee", "Employee portal", 8),
    LEGAL("legal", "Legal client portal", 8),
    PAYROLL_CLIENT("payroll", "Payroll client portal", 8),
    PAYROLL_EMPLOYEE("payroll-employee", "Payslip portal", 10),
    PROJECTS("projects", "Projects client portal", 8),
    PROPERTY_OWNER("property-owner", "Property owner portal", 10),
    PROPERTY_TENANT("property-tenant", "Tenant portal", 8),
    RECRUITMENT_CANDIDATE("candidate", "Candidate portal", 8),
    RECRUITMENT_CLIENT("recruitment", "Recruitment client portal", 8),
    SUPPLIER("supplier", "Supplier portal", 10),
    TRAINING_CLIENT("training", "Training client portal", 8),
    TRAINING_LEARNER("learner", "Learner portal", 8),
    WAREHOUSING("warehousing", "Warehousing client portal", 8);

    private final String key;
    private final String title;
    private final int minPassword;

    PortalDoor(String key, String title, int minPassword) {
        this.key = key;
        this.title = title;
        this.minPassword = minPassword;
    }

    public String key() { return key; }
    public String title() { return title; }
    public int minPassword() { return minPassword; }

    public static Optional<PortalDoor> of(String key) {
        return Arrays.stream(values()).filter(d -> d.key.equals(key)).findFirst();
    }
}
