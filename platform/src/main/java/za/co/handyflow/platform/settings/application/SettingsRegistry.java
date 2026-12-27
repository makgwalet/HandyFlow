package za.co.handyflow.platform.settings.application;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingsContributor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Every setting that the code declares. Filled once, when all beans exist; a mistake in a declaration stops the server from starting. */
@Component
public class SettingsRegistry implements SmartInitializingSingleton {

    /** The parts of the central list, in this order. An application has its own part. */
    static final Map<String, String> SECTIONS = new LinkedHashMap<>();
    static {
        SECTIONS.put("business", "Business profile");
        SECTIONS.put("structure", "Structure");
        SECTIONS.put("security", "Security");
        SECTIONS.put("documents", "Documents and numbering");
        SECTIONS.put("notifications", "Notifications");
        SECTIONS.put("integrations", "Integrations and API");
        SECTIONS.put("data", "Data and privacy");
    }

    record Entry(SettingsContributor by, SettingsContributor.Group group, SettingDefinition setting) {}

    private final ObjectProvider<SettingsContributor> beans;
    private volatile List<SettingsContributor> contributors = List.of();
    private volatile Map<String, Entry> settings = Map.of();

    SettingsRegistry(ObjectProvider<SettingsContributor> beans) { this.beans = beans; }

    /** Later than the constructor, because a module that asks for a branch's value needs this module, and this module needs that module's contributor. */
    @Override public void afterSingletonsInstantiated() { fill(beans.orderedStream().toList()); }

    void fill(List<SettingsContributor> all) {
        List<SettingsContributor> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparing((SettingsContributor c) -> !c.module().equals(SettingsContributor.CORE)).thenComparing(SettingsContributor::title));
        Map<String, Entry> found = new LinkedHashMap<>();
        Set<String> cards = new HashSet<>();
        for (SettingsContributor c : sorted) {
            boolean core = c.module().equals(SettingsContributor.CORE);
            for (var g : c.groups()) {
                need(cards.add(g.key()), g.key(), "two cards have this key");
                need(!core || SECTIONS.containsKey(g.section()), g.key(), "unknown section " + g.section());
                need(g.settings().size() <= 9, g.key(), "too many settings on one card; split it");
                for (SettingDefinition d : g.settings()) {
                    check(d);
                    need(found.put(d.key(), new Entry(c, g, d)) == null, d.key(), "two settings have this key");
                }
            }
            for (var p : c.panels()) {
                need(cards.add(p.key()), p.key(), "two cards have this key");
                need(!core || SECTIONS.containsKey(p.section()), p.key(), "unknown section " + p.section());
                need(!p.rights().isEmpty(), p.key(), "nobody may see it");
            }
        }
        contributors = List.copyOf(sorted);
        settings = java.util.Collections.unmodifiableMap(found);
    }

    private static void check(SettingDefinition d) {
        need(d.key().matches("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*){1,3}") && d.key().length() <= 100, d.key(), "is not a good key");
        need(!d.write().isEmpty(), d.key(), "nobody may change it");
        need(d.places().contains(SettingDefinition.Place.COMPANY), d.key(), "the company must be able to have a value");
        need(d.choices().isEmpty() != (d.type() == SettingDefinition.Type.CHOICE || d.type() == SettingDefinition.Type.CHOICES), d.key(), "only a choice has choices, and it needs them");
        need(!d.secondPerson(), d.key(), "asks for a second person, which is not built yet");
        try {
            Object standard = SettingRules.read(d.required() && d.standard() == null ? new SettingDefinition(d.key(), d.type(), d.label(), d.help(), null, false, d.least(), d.most(), d.unit(), d.choices(), d.places(), d.read(),
                    d.write(), d.sensitive(), d.reason(), false, d.shape(), d.decimals()) : d, d.standard());
            need(SettingRules.same(standard, d.standard()), d.key(), "the standard value is written in another way than a saved one");
        } catch (SettingRules.Wrong e) { need(false, d.key(), "the standard value is not allowed: " + e.getMessage()); }
    }

    private static void need(boolean ok, String key, String what) { if (!ok) throw new IllegalStateException("Setting " + key + ": " + what); }

    List<SettingsContributor> contributors() { return contributors; }

    Collection<Entry> all() { return settings.values(); }

    Optional<Entry> find(String key) { return Optional.ofNullable(settings.get(key)); }

    /** The value of a kept line. One that the rules of today refuse counts as not there: the module must be able to go on working. */
    static Optional<Object[]> typed(Entry e, SettingStore.Line l) {
        try {
            Object raw = l.shape() == e.setting().shape() ? l.value() : e.by().convert(e.setting().key(), l.shape(), l.value());
            return Optional.of(new Object[]{SettingRules.read(e.setting(), raw)});
        } catch (SettingRules.Wrong x) {
            org.slf4j.LoggerFactory.getLogger(SettingsRegistry.class).warn("SETTING-SKIPPED key={} tenant={} version={}: {}", l.key(), l.tenant(), l.version(), x.getMessage());
            return Optional.empty();
        }
    }
}
