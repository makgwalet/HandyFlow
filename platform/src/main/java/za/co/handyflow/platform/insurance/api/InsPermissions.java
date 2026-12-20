package za.co.handyflow.platform.insurance.api;

/**
 * The authority checks used on Insurance endpoints. The new, narrower permissions (seeded in V1427) are listed first; the three
 * original ones (INSURANCE_READ / MANAGE / ADMIN) keep working so nobody loses access when this is installed.
 * <ul>
 *   <li>Claims and premiums are more sensitive than policies: plain INSURANCE_READ does NOT show them.</li>
 *   <li>Settling a claim for a second person is given by INSURANCE_CLAIM_SETTLE_APPROVE, or by the original INSURANCE_ADMIN so a small business is never locked out.</li>
 * </ul>
 */
public final class InsPermissions {
    private InsPermissions() {}

    public static final String POLICY_READ = "hasAnyAuthority('INSURANCE_POLICY_READ','INSURANCE_POLICY_MANAGE','INSURANCE_AUDIT_READ','INSURANCE_READ','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String POLICY_MANAGE = "hasAnyAuthority('INSURANCE_POLICY_MANAGE','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String DOCUMENT_MANAGE = "hasAnyAuthority('INSURANCE_DOCUMENT_MANAGE','INSURANCE_POLICY_MANAGE','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String CLAIM_READ = "hasAnyAuthority('INSURANCE_CLAIM_READ','INSURANCE_CLAIM_MANAGE','INSURANCE_CLAIM_SETTLE_APPROVE','INSURANCE_AUDIT_READ','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String CLAIM_MANAGE = "hasAnyAuthority('INSURANCE_CLAIM_MANAGE','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String PREMIUM_READ = "hasAnyAuthority('INSURANCE_PREMIUM_READ','INSURANCE_PREMIUM_MANAGE','INSURANCE_AUDIT_READ','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String PREMIUM_MANAGE = "hasAnyAuthority('INSURANCE_PREMIUM_MANAGE','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String EXPORT = "hasAnyAuthority('INSURANCE_EXPORT','INSURANCE_MANAGE','INSURANCE_ADMIN')";
    public static final String APPROVE = "hasAnyAuthority('INSURANCE_CLAIM_SETTLE_APPROVE','INSURANCE_ADMIN')";
    public static final String SETTINGS = "hasAuthority('INSURANCE_ADMIN')";
}
