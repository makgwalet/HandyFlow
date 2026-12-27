package za.co.handyflow.platform.shared;

import java.util.Map;
import java.util.UUID;

/**
 * How a module asks whether a branch has a value of its own. Only a setting whose module asks here may be {@link SettingDefinition#perBranch}; otherwise a branch could be
 * given a value that does nothing.
 */
public interface SettingOverrides {

    /**
     * The values set for the unit behind one of the module's own records, or for the nearest unit above it, or for its legal entity. A key that is missing has none: the
     * company's value applies, which the module reads from its own table. A key that is there with null was set to empty.
     *
     * @param record for example the ID of an Invoicing branch or a fuel depot; null gives nothing
     */
    Map<String, Object> of(TenantId tenant, ScopeFilter.Source source, UUID record, String... keys);

    /** The value for the record: its own when there is one, else the company's. */
    @SuppressWarnings("unchecked")
    static <T> T pick(Map<String, Object> own, String key, T company) { return own.containsKey(key) ? (T) own.get(key) : company; }
}
