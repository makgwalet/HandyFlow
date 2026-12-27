package za.co.handyflow.platform.settings.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** One value by its definition, and which declarations the server refuses to start with. */
class SettingRulesTest {

    private static SettingDefinition of(Type type) { return SettingDefinition.of("a.b", type, "Label", null, type == Type.YES_NO ? (Object) false : null, Set.of("R"), "W"); }

    private static String refused(SettingDefinition d, Object raw) { return assertThrows(SettingRules.Wrong.class, () -> SettingRules.read(d, raw)).getMessage(); }

    @Test @DisplayName("Text is trimmed, blank is empty, and only what may be empty may be")
    void text() {
        assertEquals("Zeta", SettingRules.read(of(Type.TEXT), "  Zeta "));
        assertNull(SettingRules.read(of(Type.TEXT), "   "));
        assertEquals("Fill this in.", refused(of(Type.TEXT).must(), " "));
        assertEquals("Use at most 3 characters.", refused(of(Type.TEXT).atMost(3), "abcd"));
        assertEquals("Enter text.", refused(of(Type.TEXT), 12));
        assertTrue(refused(of(Type.EMAIL), "zeta").startsWith("Enter an email"));
        assertTrue(refused(of(Type.PHONE), "ring me").startsWith("Enter a phone"));
    }

    @Test @DisplayName("Numbers: a comma counts as a point, limits hold, and a power of ten is no number")
    void numbers() {
        SettingDefinition pct = of(Type.PERCENT).between(0, 10);
        assertEquals(new BigDecimal("2.5"), SettingRules.read(pct, "2,5"));
        assertEquals("Enter a number from 0 to 10.", refused(pct, "11"));
        assertEquals("Use at most 2 decimals.", refused(pct, "1.234"));
        assertEquals("Enter a number.", refused(pct, "1e9"));
        assertEquals(72, SettingRules.read(of(Type.WHOLE), "72"));
        assertEquals("Enter a whole number.", refused(of(Type.WHOLE), "7.5"));
        assertEquals("Enter a whole number.", refused(of(Type.WHOLE), "99999999999"));
        assertEquals(List.of(1, 3, 7), SettingRules.read(of(Type.WHOLE_LIST), List.of(1, 3, 7)));
    }

    @Test @DisplayName("A choice comes from the list")
    void choices() {
        SettingDefinition one = of(Type.CHOICE).from(new Choice("A", "a"), new Choice("B", "b")), many = of(Type.CHOICES).from(new Choice("A", "a"), new Choice("B", "b"));
        assertEquals("A", SettingRules.read(one, "A"));
        assertEquals("Choose one of the list.", refused(one, "C"));
        assertEquals(List.of("A", "B"), SettingRules.read(many, List.of("B", "A", "B")));
        assertEquals("Choose one of the list.", refused(many, List.of("A", "C")));
        assertEquals("Choose yes or no.", refused(of(Type.YES_NO), "yes"));
    }

    @Test @DisplayName("Equal values are written in the same way, so 2.50 is not a change of 2.5, and a token changes with the value")
    void same() {
        assertTrue(SettingRules.same(new BigDecimal("2.50"), new BigDecimal("2.5")));
        assertTrue(SettingRules.same("", null));
        assertFalse(SettingRules.same(BigDecimal.ZERO, null));
        assertNotEquals(SettingRules.token(1, "a"), SettingRules.token(1, "b"));
        assertNotEquals(SettingRules.token(1, "a"), SettingRules.token(2, "a"));
        assertEquals("•••• 6789", SettingRules.shown(of(Type.TEXT).hidden(), "123456789"));
        assertEquals("••••", SettingRules.shown(of(Type.TEXT).hidden(), "1234"));
    }

    private static void started(SettingDefinition... settings) {
        new SettingsRegistry(null).fill(List.of(new SettingsContributor() {
            @Override public String module() { return CORE; }
            @Override public String title() { return "Test"; }
            @Override public List<Group> groups() { return List.of(new Group("a", "business", "A", null, Arrays.asList(settings))); }
            @Override public Map<String, Object> read(TenantId t) { return Map.of(); }
            @Override public void write(Write w) { }
        }));
    }

    @Test @DisplayName("A mistake in a declaration stops the server from starting, also one that asks for a second person")
    void declarations() {
        started(of(Type.TEXT));
        SettingDefinition d = of(Type.TEXT);
        assertThrows(IllegalStateException.class, () -> started(d, d));
        assertThrows(IllegalStateException.class, () -> started(of(Type.CHOICE)));
        assertThrows(IllegalStateException.class, () -> started(SettingDefinition.of("a.b", Type.WHOLE, "L", null, 9, Set.of(), "W").between(1, 5)));
        assertThrows(IllegalStateException.class, () -> started(SettingDefinition.of("NoKey", Type.TEXT, "L", null, null, Set.of(), "W")));
        assertThrows(IllegalStateException.class, () -> started(SettingDefinition.of("a.b", Type.TEXT, "L", null, null, Set.of("R"))));
        SettingDefinition two = new SettingDefinition("a.b", Type.TEXT, "L", null, null, false, null, null, null, List.of(), Set.of(SettingDefinition.Place.COMPANY), Set.of(), Set.of("W"), false, false, true, 1, 2);
        assertTrue(assertThrows(IllegalStateException.class, () -> started(two)).getMessage().contains("second person"));
    }
}
