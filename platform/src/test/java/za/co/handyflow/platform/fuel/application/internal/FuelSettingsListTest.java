package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelComplianceItem;
import za.co.handyflow.platform.fuel.domain.model.FuelSettings;
import za.co.handyflow.platform.fuel.domain.repository.FuelSettingsRepository;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingsContributor.Group;
import za.co.handyflow.platform.shared.SettingsContributor.Write;
import za.co.handyflow.platform.shared.TenantId;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Fuel's settings go through the services of the module, which save more than one card at a time. So each setting is changed by itself here, and every other one must stay. */
class FuelSettingsListTest {

    static final TenantId ZETA = TenantId.of(UUID.randomUUID());
    FuelSettings row;
    FuelSettingsList list;

    @BeforeEach void module() {
        row = null;
        var repo = (FuelSettingsRepository) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{FuelSettingsRepository.class}, (p, m, a) -> switch (m.getName()) {
            case "findByTenant" -> Optional.ofNullable(row);
            case "save" -> row = (FuelSettings) a[0];
            default -> throw new UnsupportedOperationException(m.getName());
        });
        list = new FuelSettingsList(new FuelSettingsService(repo), new FuelDipToleranceService(repo),
                new FuelEligibilityService(null, null, null, null, null, null, null, null, null, null, null, null, repo, null));
    }

    private static String plain(Object v) {
        return v instanceof BigDecimal n ? n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString() : String.valueOf(v);
    }

    /** Another value that the definition allows. */
    private static Object other(SettingDefinition d, Object now) {
        return switch (d.type()) {
            case YES_NO -> !(Boolean) now;
            case WHOLE -> d.least().intValue() + 7;
            case DECIMAL, MONEY, PERCENT -> d.least() == null ? new BigDecimal("3.25") : d.least().add(new BigDecimal("3.25"));
            case CHOICES -> List.of(d.choices().get(1).value());
            case PHONE -> "+27 31 555 0100";
            default -> d.key().endsWith("time_zone") ? "Africa/Lagos" : "Control room";
        };
    }

    @Test @DisplayName("A company that never saved anything has the standard value everywhere")
    void standard() {
        Map<String, Object> now = list.read(ZETA);
        for (Group g : list.groups()) for (SettingDefinition d : g.settings()) {
            assertTrue(now.containsKey(d.key()), d.key() + " is not read");
            assertEquals(plain(d.standard()), plain(now.get(d.key())), d.key());
        }
        assertEquals(list.groups().stream().mapToInt(g -> g.settings().size()).sum(), now.size());
    }

    @Test @DisplayName("Each setting is saved where it is read from, and changes no other; and it can go back")
    void eachAlone() {
        for (Group g : list.groups()) for (SettingDefinition d : g.settings()) {
            if (d.key().startsWith("fuel.drivers.emergency_")) continue;   // the two go together, below
            Map<String, Object> before = list.read(ZETA), values = new HashMap<>();
            g.settings().forEach(x -> values.put(x.key(), before.get(x.key())));
            Object wanted = other(d, before.get(d.key()));
            values.put(d.key(), wanted);
            list.write(new Write(ZETA, null, g.key(), values, Set.of(d.key()), Set.of(), null));
            Map<String, Object> after = list.read(ZETA);
            assertEquals(plain(wanted), plain(after.get(d.key())), d.key());
            after.forEach((k, v) -> { if (!k.equals(d.key())) assertEquals(plain(before.get(k)), plain(v), "changing " + d.key() + " also changed " + k); });
            values.put(d.key(), d.standard());
            list.write(new Write(ZETA, null, g.key(), values, Set.of(d.key()), Set.of(d.key()), null));
            assertEquals(plain(d.standard()), plain(list.read(ZETA).get(d.key())), d.key() + " back");
        }
    }

    @Test @DisplayName("The rules across fields: an SMS limit under the tolerance, a contact without a number, a time zone that does not exist")
    void across() {
        Map<String, Object> dips = new HashMap<>(Map.of(FuelSettingsList.TOLERANCE_LITRES, new BigDecimal("100"), FuelSettingsList.SMS_LITRES, new BigDecimal("50")));
        assertEquals(Set.of(FuelSettingsList.SMS_LITRES), list.check("fuel.dips", dips).keySet());
        dips.put(FuelSettingsList.SMS_LITRES, new BigDecimal("100"));
        assertTrue(list.check("fuel.dips", dips).isEmpty());
        assertEquals(Set.of("fuel.drivers.emergency_phone"), list.check("fuel.drivers", Map.of("fuel.drivers.emergency_name", "Control room")).keySet());
        assertEquals(1, list.check("fuel.reports", Map.of("fuel.reports.time_zone", "Mars/Base")).size());
    }

    @Test @DisplayName("The choices are the ones the module knows")
    void choices() {
        Map<String, Set<String>> have = list.groups().stream().flatMap(g -> g.settings().stream()).filter(d -> !d.choices().isEmpty())
                .collect(Collectors.toMap(SettingDefinition::key, d -> d.choices().stream().map(Choice::value).collect(Collectors.toSet())));
        assertEquals(FuelComplianceItem.ACTIVITIES, have.get("fuel.licences.blocking"));
        assertEquals(FuelSettings.POD_EXCEPTION_TYPES, have.get("fuel.deliveries.without_receiver"));
    }
}
