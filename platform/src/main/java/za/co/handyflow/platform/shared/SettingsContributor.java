package za.co.handyflow.platform.shared;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What one module puts into Settings. A module declares a bean of this; the settings module finds it at start-up, as support actions are found.
 * <p>
 * It is an adapter: the company's values stay in the table where the module has always kept them, and {@link #read} and {@link #write} go through the module's own service,
 * so nothing is stored twice and the module's own rules still apply. Settings adds the screen, the rights, the history and the values of single branches.
 */
public interface SettingsContributor {

    String CORE = "core";

    /** The module a company needs for these, or {@link #CORE}. */
    String module();

    String title();

    List<Group> groups();

    /** Lists and tools that are not single values, such as number series. They have their own endpoints; Settings only knows where they belong and who sees them. */
    default List<Panel> panels() { return List.of(); }

    /** The company's values of every setting here, by key. A key that is left out counts as empty. */
    Map<String, Object> read(TenantId tenant);

    /** Saves one group for the company. Runs in the transaction of the save; an exception undoes all of it. */
    void write(Write w);

    /** Rules across the fields of a group. The problem by key; empty when all is well. The values are complete and each is right by itself. */
    default Map<String, String> check(String group, Map<String, Object> values) { return Map.of(); }

    /** Reads a value that was kept in an older shape. */
    default Object convert(String key, int shape, Object old) { return old; }

    /** One card on the screen, saved as one. @param section which part of the central list, for {@link #CORE} only */
    record Group(String key, String section, String title, String help, List<SettingDefinition> settings) {}

    /** @param screen the name the web app knows it by @param rights any one of these shows it */
    record Panel(String key, String section, String title, String help, String screen, Set<String> rights) {}

    /** @param values all values of the group after the change @param changed the keys that were changed @param reset those of them that go back to the standard */
    record Write(TenantId tenant, UUID person, String group, Map<String, Object> values, Set<String> changed, Set<String> reset, String reason) {
        public String text(String key) { return (String) values.get(key); }
        public boolean on(String key) { return Boolean.TRUE.equals(values.get(key)); }
        public Integer whole(String key) { return (Integer) values.get(key); }
        public java.math.BigDecimal decimal(String key) { return (java.math.BigDecimal) values.get(key); }
        @SuppressWarnings("unchecked") public <T> List<T> list(String key) { return values.get(key) == null ? List.of() : (List<T>) values.get(key); }
    }
}
