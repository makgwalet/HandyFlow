package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringSettingsRules;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringSettingsRules.Settings;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class MonitoringSettingsRulesTest {
    private static Settings s(String threshold, Integer back, Integer win, Integer look, String... off) {
        return new Settings(threshold == null ? null : new BigDecimal(threshold), back, win, look, new TreeSet<>(Arrays.asList(off)));
    }

    @Test
    void noSettingsIsAllowed() { assertNull(MonitoringSettingsRules.problem(Settings.none())); }

    @Test
    void limitsAreChecked() {
        assertNull(MonitoringSettingsRules.problem(s("75000", 14, 0, 365, "WEEKEND_POSTING")));
        assertNotNull(MonitoringSettingsRules.problem(s("0", null, null, null)));
        assertNotNull(MonitoringSettingsRules.problem(s("-5", null, null, null)));
        assertNotNull(MonitoringSettingsRules.problem(s("2000000000", null, null, null)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, 0, null, null)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, 366, null, null)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, null, -1, null)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, null, 31, null)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, null, null, 401)));
        assertNotNull(MonitoringSettingsRules.problem(s(null, null, null, null, "NOT_A_RULE")));
    }

    @Test
    void requestThenSavedThenBuiltIn() {
        assertEquals(5, (int) MonitoringSettingsRules.pick(5, 7, 9));
        assertEquals(7, (int) MonitoringSettingsRules.pick(null, 7, 9));
        assertEquals(9, (int) MonitoringSettingsRules.pick(null, null, 9));
    }

    @Test
    void disabledRulesAreDroppedAndListsRoundTrip() {
        var a = new za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.Candidate("WEEKEND_POSTING", "LOW", "JOURNAL", List.of(), List.of(), "f1", "s", "d", null, null);
        var b = new za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.Candidate("SOD_CONFLICT", "HIGH", "USER", List.of(), List.of(), "f2", "s", "d", null, null);
        assertEquals(2, MonitoringSettingsRules.withoutDisabled(List.of(a, b), Set.of()).size());
        assertEquals(List.of(b), MonitoringSettingsRules.withoutDisabled(List.of(a, b), Set.of("WEEKEND_POSTING")));
        assertEquals("SOD_CONFLICT,WEEKEND_POSTING", MonitoringSettingsRules.join(Set.of("WEEKEND_POSTING", "SOD_CONFLICT")));
        assertEquals(Set.of("A", "B"), MonitoringSettingsRules.split("B, A,,"));
        assertTrue(MonitoringSettingsRules.split(null).isEmpty());
    }

    /** Every rule the scan can raise must be switchable, so a new rule added without a description here is caught. */
    @Test
    void everyRuleTheScanRaisesIsListed() throws Exception {
        String src = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal/MonitoringRules.java"));
        Matcher m = Pattern.compile("new Candidate\\(\"([A-Z_]+)\"").matcher(src);
        Set<String> raised = new TreeSet<>();
        while (m.find()) raised.add(m.group(1));
        assertEquals(raised, new TreeSet<>(MonitoringSettingsRules.RULES.keySet()));
    }

    @Test
    void scanUsesTheSavedSettings() throws Exception {
        String svc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal/AuditMonitoringService.java"));
        assertTrue(svc.contains("settings.saved(tenant)") && svc.contains("withoutDisabled("));
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1143__audit_monitoring_settings.sql"));
        assertTrue(sql.contains("IF NOT EXISTS"));
    }
}
