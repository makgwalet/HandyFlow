package za.co.handyflow.platform.settings.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.settings.application.SettingPlaces.At;
import za.co.handyflow.platform.settings.application.SettingStore.Line;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Starts the changes whose day has come: writes a company's value into its module. A branch's value counts from its day on without this; the line is only marked. */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookedSettings {

    private static final int AT_A_TIME = 500;

    private final SettingStore store;
    private final SettingsRegistry registry;
    private final TransactionTemplate tx;
    private final SchedulerLease lease;

    @Scheduled(cron = "20 */5 * * * *", zone = "Africa/Johannesburg")
    public void run() { lease.runExclusively("settings-booked-changes", Duration.ofMinutes(4), this::start); }

    void start() {
        // What was booked together for one card starts together, because its fields may depend on each other.
        Map<List<Object>, List<Line>> cards = store.due(AT_A_TIME).stream().collect(Collectors.groupingBy(l -> List.of(l.tenant(), l.change(), registry.find(l.key()).map(e -> e.group().key()).orElse("?")),
                LinkedHashMap::new, Collectors.toList()));
        for (List<Line> card : cards.values()) {
            TenantId tenant = TenantId.of(card.get(0).tenant());
            try { tx.executeWithoutResult(t -> apply(tenant, card)); }
            catch (RuntimeException e) {
                log.warn("SETTING-NOT-STARTED tenant={} keys={}: {}", tenant.getValue(), card.stream().map(Line::key).toList(), e.getMessage());
                try { tx.executeWithoutResult(t -> card.forEach(l -> store.close(tenant, l.id(), "FAILED", null, "It could not start: " + e.getMessage()))); }
                catch (RuntimeException again) { log.error("SETTING-NOT-STARTED could not be written down either, tenant={}", tenant.getValue(), again); }
            }
        }
    }

    private void apply(TenantId tenant, List<Line> card) {
        store.lock(tenant);
        // Cancelled since the list was read.
        card = card.stream().filter(l -> store.close(tenant, l.id(), "LIVE", null, null)).toList();
        if (card.isEmpty() || !card.get(0).isAt(At.COMPANY)) return;
        var first = registry.find(card.get(0).key()).orElseThrow(() -> new IllegalStateException("this setting does not exist any more"));
        SettingsContributor by = first.by();
        Map<String, Object> read = by.read(tenant), values = new LinkedHashMap<>();
        first.group().settings().forEach(d -> values.put(d.key(), read.get(d.key())));
        Set<String> changed = new LinkedHashSet<>(), reset = new LinkedHashSet<>();
        for (Line l : card) {
            var e = registry.find(l.key()).orElseThrow();
            changed.add(l.key());
            if (l.kind().equals("RESET")) { reset.add(l.key()); values.put(l.key(), e.setting().standard()); }
            else values.put(l.key(), SettingsRegistry.typed(e, l).orElseThrow(() -> new IllegalStateException("this value is not allowed any more"))[0]);
        }
        var wrong = by.check(first.group().key(), values);
        if (!wrong.isEmpty()) throw new IllegalStateException(wrong.values().iterator().next());
        by.write(new SettingsContributor.Write(tenant, card.get(0).by(), first.group().key(), values, changed, reset, card.get(0).reason()));
    }
}
