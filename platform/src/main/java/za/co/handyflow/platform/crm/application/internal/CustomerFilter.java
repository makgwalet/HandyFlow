package za.co.handyflow.platform.crm.application.internal;

import java.util.Locale;
import java.util.UUID;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.domain.model.LeadSource;

/**
 * The narrowing choices on the customer list. Pure. Anything left out means "all".
 * {@code unowned} wins over {@code ownerId}: a record cannot be both.
 */
public record CustomerFilter(CustomerType type, CustomerStatus status, UUID ownerId, boolean unowned, LeadSource source, String tag) {
    public static final CustomerFilter NONE = new CustomerFilter(null, null, null, false, null, null);
    public static final String NO_TAG = "";
    public static final UUID NO_OWNER = new UUID(0L, 0L);

    /** The tag as stored (lower case, spaces collapsed); blank means no tag filter. An odd tag simply matches nothing. */
    public String cleanTag() { return tag == null || tag.isBlank() ? NO_TAG : tag.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "); }

    public boolean isEmpty() {
        return type == null && status == null && ownerId == null && !unowned && source == null && cleanTag().isEmpty();
    }

    /** The text the list is searched for with a filter on: lower case, with LIKE's wildcards made literal (escape character is a backslash). */
    public static String containsPattern(String search) {
        if (search == null || search.isBlank()) return "";
        String s = search.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + s + "%";
    }

    /** True when the list is narrowed by a search or by any choice. */
    public boolean narrows(String search) { return !isEmpty() || !containsPattern(search).isEmpty(); }
}
