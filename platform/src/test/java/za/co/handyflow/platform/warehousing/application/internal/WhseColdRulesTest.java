package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Cold-chain (0984): limits, readings, excursions, and the wiring of the service, controller and migration. */
class WhseColdRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void limitRules() {
        assertThat(msg(() -> WhseColdRules.checkLimits(d("2"), d("8")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("-25"), null))).isNull();
        assertThat(msg(() -> WhseColdRules.checkLimits(null, d("8")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("-80"), d("60")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkLimits(null, null)).contains("lowest limit, a highest limit")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("8"), d("2"))).contains("must be below")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("5"), d("5"))).contains("must be below")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("-80.1"), null)).contains("between -80 and 60")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(null, d("60.1"))).contains("between -80 and 60")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("-81"), d("2"))).contains("lowest limit")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("2"), d("61"))).contains("highest limit")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("2.55"), d("8"))).contains("one decimal")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkLimits(d("2.50"), d("8.0")))).isNull(); // trailing zeros are fine
    }

    @Test
    void readingRules() {
        assertThat(msg(() -> WhseColdRules.checkReading(d("4.5")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReading(d("-80")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReading(d("60")))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReading(null)).contains("Give the temperature")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkReading(d("60.5"))) != null).isTrue();
        assertThat(msg(() -> WhseColdRules.checkReading(d("-80.5"))) != null).isTrue();
        assertThat(msg(() -> WhseColdRules.checkReading(d("4.55"))).contains("one decimal")).isTrue();
    }

    @Test
    void readingTime() {
        Instant now = Instant.parse("2026-12-23T12:00:00Z");
        assertThat(msg(() -> WhseColdRules.checkReadAt(now, now))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReadAt(now.plus(Duration.ofMinutes(5)), now))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReadAt(now.plus(Duration.ofMinutes(6)), now)).contains("future")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkReadAt(now.minus(Duration.ofDays(31)), now))).isNull();
        assertThat(msg(() -> WhseColdRules.checkReadAt(now.minus(Duration.ofDays(31)).minusSeconds(1), now)).contains("31 days")).isTrue();
    }

    @Test
    void notes() {
        assertThat(msg(() -> WhseColdRules.checkNote(null, "The note"))).isNull();
        assertThat(msg(() -> WhseColdRules.checkNote("x".repeat(300), "The note"))).isNull();
        assertThat(msg(() -> WhseColdRules.checkNote("x".repeat(301), "The note")).contains("The note can be at most 300")).isTrue();
        assertThat(msg(() -> WhseColdRules.checkAckNote("Moved stock"))).isNull();
        assertThat(msg(() -> WhseColdRules.checkAckNote("abcd")) != null).isTrue();
        assertThat(msg(() -> WhseColdRules.checkAckNote("  ab  ")) != null).isTrue();
        assertThat(msg(() -> WhseColdRules.checkAckNote(null)) != null).isTrue();
        assertThat(msg(() -> WhseColdRules.checkAckNote("abcde"))).isNull();
        assertThat(msg(() -> WhseColdRules.checkAckNote("x".repeat(300)))).isNull();
        assertThat(msg(() -> WhseColdRules.checkAckNote("x".repeat(301))) != null).isTrue();
    }

    @Test
    void classification() {
        assertThat(WhseColdRules.classify(d("5"), d("2"), d("8"))).isEqualTo("OK");
        assertThat(WhseColdRules.classify(d("2"), d("2"), d("8"))).isEqualTo("OK");   // exactly on a limit is inside
        assertThat(WhseColdRules.classify(d("8"), d("2"), d("8"))).isEqualTo("OK");
        assertThat(WhseColdRules.classify(d("1.9"), d("2"), d("8"))).isEqualTo("LOW");
        assertThat(WhseColdRules.classify(d("8.1"), d("2"), d("8"))).isEqualTo("HIGH");
        assertThat(WhseColdRules.classify(d("-30"), d("-25"), null)).isEqualTo("LOW");
        assertThat(WhseColdRules.classify(d("30"), d("-25"), null)).isEqualTo("OK");  // only a lowest limit: no highest check
        assertThat(WhseColdRules.classify(d("-30"), null, d("-18"))).isEqualTo("OK"); // only a highest limit: no lowest check
        assertThat(WhseColdRules.classify(d("-10"), null, d("-18"))).isEqualTo("HIGH");
        assertThat(WhseColdRules.classify(d("50"), null, null)).isEqualTo("UNCHECKED");
        assertThat(WhseColdRules.isExcursion("LOW")).isTrue();
        assertThat(WhseColdRules.isExcursion("HIGH")).isTrue();
        assertThat(WhseColdRules.isExcursion("OK")).isFalse();
        assertThat(WhseColdRules.isExcursion("UNCHECKED")).isFalse();
    }

    private static String method(String src, String marker) {
        int i = src.indexOf(marker);
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void serviceWiring() throws Exception {
        String svc = strip(read("application/internal/WhseColdService.java"));
        String set = method(svc, "public Limits setLimits");
        assertThat(set.contains("needActor(actor)")).isTrue();
        assertThat(set.contains("WhseColdRules.checkLimits(min, max)")).isTrue();
        assertThat(set.contains("requireLocation(t, locationId)")).isTrue();
        assertThat(set.contains("ON CONFLICT (location_id) DO UPDATE")).isTrue();
        assertThat(set.contains("\"WHSE_TEMP_LIMITS_SET\"")).isTrue();
        String clr = method(svc, "public void clearLimits");
        assertThat(clr.contains("DELETE FROM whse_location_temp_limits WHERE location_id = ? AND tenant_id = ?")).isTrue();
        assertThat(clr.contains("if (n == 0) throw new ResourceNotFoundException")).isTrue();
        assertThat(clr.contains("\"WHSE_TEMP_LIMITS_CLEARED\"")).isTrue();
        String rec = method(svc, "public Reading record");
        assertThat(rec.contains("needActor(actor)")).isTrue();
        assertThat(rec.contains("WhseColdRules.checkReading(readingC)")).isTrue();
        assertThat(rec.contains("WhseColdRules.checkNote(note, \"The note\")")).isTrue();
        assertThat(rec.contains("readAt == null ? Instant.now() : readAt")).isTrue();
        assertThat(rec.contains("WhseColdRules.checkReadAt(at, Instant.now())")).isTrue();
        assertThat(rec.contains("requireLocation(t, locationId)")).isTrue();
        assertThat(rec.contains("WhseColdRules.classify(readingC, min, max)")).isTrue();
        assertThat(rec.contains("min_c, max_c, result, recorded_by) VALUES")).isTrue();
        assertThat(rec.contains("\"WHSE_TEMP_READING\"")).isTrue();
        assertThat(rec.contains("note == null || note.isBlank() ? null : note.strip()")).isTrue();
        assertThat(rec.contains("FROM whse_location_temp_limits WHERE location_id = ? AND tenant_id = ?")).isTrue();
        String ack = method(svc, "public Reading acknowledge");
        assertThat(ack.contains("WhseColdRules.checkAckNote(note)")).isTrue();
        assertThat(ack.contains("FOR UPDATE")).isTrue();
        assertThat(ack.contains("if (!WhseColdRules.isExcursion(parts[0])) throw new IllegalStateException")).isTrue();
        assertThat(ack.contains("if (!parts[1].isEmpty()) throw new IllegalStateException")).isTrue();
        assertThat(ack.contains("SET ack_by = ?, ack_at = now(), ack_note = ?")).isTrue();
        assertThat(ack.contains("note.strip()")).isTrue();
        assertThat(ack.contains("\"WHSE_TEMP_EXCURSION_ACKNOWLEDGED\"")).isTrue();
        assertThat(svc.contains("UPDATE whse_temperature_readings SET reading_c")).isFalse();
        assertThat(svc.contains("DELETE FROM whse_temperature_readings")).isFalse();
        String rd = method(svc, "public List<Reading> readings");
        assertThat(rd.contains("AND r.read_at >= ?")).isTrue();
        assertThat(rd.contains("AND r.read_at < ?")).isTrue();
        assertThat(rd.contains("if (excursionsOnly || openOnly) sql.append(\" AND r.result IN ('LOW', 'HIGH')\")")).isTrue();
        assertThat(rd.contains("if (openOnly) sql.append(\" AND r.ack_at IS NULL\")")).isTrue();
        assertThat(rd.contains("ORDER BY r.read_at DESC, r.recorded_at DESC LIMIT 500")).isTrue();
        assertThat(svc.contains("deleted_at IS NULL")).isTrue();
        assertThat(svc.contains("quarantine")).isFalse();
        assertThat(svc.contains("whse_inventory")).isFalse();
    }

    @Test
    void migrationAndController() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1495__warehousing_cold_chain.sql"));
        assertThat(sql.contains("CHECK (min_c IS NOT NULL OR max_c IS NOT NULL)")).isTrue();
        assertThat(sql.contains("CHECK (min_c IS NULL OR max_c IS NULL OR min_c < max_c)")).isTrue();
        assertThat(sql.contains("CHECK (result IN ('OK', 'UNCHECKED', 'LOW', 'HIGH'))")).isTrue();
        assertThat(sql.contains("RAISE EXCEPTION 'A temperature reading cannot be deleted'")).isTrue();
        assertThat(sql.contains("RAISE EXCEPTION 'This reading has already been acknowledged'")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON whse_temperature_readings")).isTrue();
        assertThat(sql.contains("length(btrim(ack_note)) >= 5")).isTrue();
        assertThat(sql.contains("IF OLD.ack_at IS NOT NULL THEN")).isTrue();
        assertThat(sql.contains("OR NEW.result IS DISTINCT FROM OLD.result")).isTrue();
        assertThat(sql.contains("OR NEW.min_c IS DISTINCT FROM OLD.min_c OR NEW.max_c IS DISTINCT FROM OLD.max_c")).isTrue();
        String c = strip(read("api/WhseColdController.java"));
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("RECORD = \"hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_DISPATCH','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("WORK = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        String[][] map = {{" limits()", "READ"}, {" setLimits(", "WORK"}, {" clearLimits(", "WORK"}, {" readings(", "READ"}, {" record(", "RECORD"}, {" acknowledge(", "WORK"}};
        for (String[] p : map) {
            int at = c.indexOf(p[0]);
            assertThat(at > 0 && c.substring(Math.max(0, at - 450), at).contains("@PreAuthorize(" + p[1] + ")")).isTrue();
        }
        assertThat(count(c, "featureGuard.requireModule(\"warehousing\")")).isEqualTo(6);
    }
}
