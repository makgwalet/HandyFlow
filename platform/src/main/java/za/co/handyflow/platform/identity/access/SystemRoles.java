package za.co.handyflow.platform.identity.access;

import java.util.Set;

/** The roles that HandyFlow makes in every company. They are found by roles.system_key; their names are the same words and cannot be changed or used for other roles. */
public final class SystemRoles {

    public static final String OWNER = "OWNER", ADMINISTRATOR = "ADMINISTRATOR", BEFORE_SPLIT = "BEFORE_SPLIT";

    /** Names a company cannot give to a role of its own. ADMIN is left out of use so that nobody takes an old habit for the Owner role. */
    public static final Set<String> RESERVED_NAMES = Set.of("OWNER", "ADMINISTRATOR", "ADMIN", "BEFORE THE SPLIT");

    private SystemRoles() {}

    /** Only an Owner gives or takes these: the first makes somebody an Owner, the other holds the approvals that administrators no longer get. */
    public static boolean ownersOnly(String systemKey) { return OWNER.equals(systemKey) || BEFORE_SPLIT.equals(systemKey); }

    /** Its rights are HandyFlow's to set. The company copies the role to change them. */
    public static boolean fixed(String systemKey) { return OWNER.equals(systemKey) || ADMINISTRATOR.equals(systemKey); }
}
