package za.co.handyflow.platform.shared;

import java.util.Set;
import java.util.UUID;

/**
 * One kind of record that people choose from a list, such as customers. The module that owns the record implements this; {@code GET /api/v1/lookups/{kind}} finds it.
 */
public interface LookupProvider {

    /** The last part of the address: {@code customers}. */
    String kind();

    /** The module key when the module's own screens refuse a company without it. Null when that is decided by the entitlement switches, which know the address. */
    default String module() { return null; }

    /** The same right as the module's own list of these records. */
    boolean mayRead(TenantId tenant, Set<String> held, UUID user);

    /** Which records this person may see, also those that can no longer be chosen. */
    Lookup lookup(TenantId tenant, Set<String> held, UUID user);

    /**
     * @param records with search columns and one order; without deleted records
     * @param label   SQL of the text that is shown
     * @param hint    SQL of a short second line that tells two equal labels apart, or null in SQL. No identity numbers, bank details or pay.
     * @param status  SQL
     * @param open    SQL condition: can still be chosen. A record that a form already holds is shown whether or not it can be chosen.
     */
    record Lookup(ListQuery records, String label, String hint, String status, String open) {}

    static boolean any(Set<String> held, String... rights) {
        for (String r : rights) if (held.contains(r)) return true;
        return false;
    }
}
