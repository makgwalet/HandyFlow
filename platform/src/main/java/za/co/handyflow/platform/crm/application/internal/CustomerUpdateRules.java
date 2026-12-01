package za.co.handyflow.platform.crm.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Small pure rules for editing a customer. */
public final class CustomerUpdateRules {
    private static final List<String> ADDRESS_KEYS = List.of("street", "suburb", "city", "province", "postalCode", "country");

    private CustomerUpdateRules() {}

    /**
     * The edit form offers "Type", but a lead only becomes a customer through Convert (which sets the pipeline and checks the work done),
     * so editing the type is refused with a pointer instead of being silently ignored. Same type or none given is fine.
     */
    public static String typeChangeProblem(String current, String requested) {
        if (requested == null || requested.equals(current)) return null;
        return "The type cannot be changed by editing. Use " + ("LEAD".equals(current) ? "Convert to customer" : "Move back to lead") + " instead.";
    }

    /** One readable line for an address, known parts first in a fixed order, then any others; null for none. */
    public static String addressText(Map<String, String> address) {
        if (address == null || address.isEmpty()) return null;
        List<String> parts = new ArrayList<>();
        for (String k : ADDRESS_KEYS) add(parts, address.get(k));
        address.entrySet().stream().filter(e -> !ADDRESS_KEYS.contains(e.getKey())).sorted(Map.Entry.comparingByKey()).forEach(e -> add(parts, e.getValue()));
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    private static void add(List<String> parts, String v) { if (v != null && !v.isBlank()) parts.add(v.trim()); }
}
