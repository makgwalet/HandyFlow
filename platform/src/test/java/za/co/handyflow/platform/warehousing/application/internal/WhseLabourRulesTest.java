package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Warehouse labour (0992): the rules, and the wiring of the service, controller and migration. */
class WhseLabourRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static Instant at(String iso) { return Instant.parse(iso); }

    private static String method(String src, String marker, String stopAt) {
        int at = src.indexOf(marker);
        assertThat(at >= 0).isTrue();
        int next = src.indexOf(stopAt, at + marker.length());
        return src.substring(at, next < 0 ? src.length() : next);
    }

    @Test
    void taskTypesAndReasons() {
        assertThat(WhseLabourRules.checkTaskType(" pick ").equals("PICK")).isTrue();
        assertThat(WhseLabourRules.checkTaskType("OTHER").equals("OTHER")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkTaskType("DANCE")).contains("one of")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkTaskType(null)).contains("one of")).isTrue();
        assertThat(WhseLabourRules.TASK_TYPES.size() == 7).isTrue();
        assertThat(WhseLabourRules.checkReason("  Forgot to stop  ").equals("Forgot to stop")).isTrue();
        assertThat(WhseLabourRules.checkReason("12345").equals("12345")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkReason("1234")).contains("at least 5")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkReason("    ab   ")).contains("at least 5")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkReason(null)).contains("at least 5")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkReason("x".repeat(500)))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkReason("x".repeat(501))).contains("at most 500")).isTrue();
    }

    @Test
    void correctionRules() {
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(30))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(-30))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(1440))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(-1440))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(0)).contains("zero")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(null)).contains("zero")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(1441)).contains("at most 1440")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionMinutes(-1441)).contains("at most 1440")).isTrue();
        LocalDate today = LocalDate.of(2026, 12, 23);
        assertThat(msg(() -> WhseLabourRules.checkCorrectionDate(today, today))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionDate(today.minusDays(40), today))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionDate(today.plusDays(1), today)).contains("future")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkCorrectionDate(null, today)).contains("date")).isTrue();
    }

    @Test
    void whoMayStop() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(msg(() -> WhseLabourRules.checkCanStop(a, a, false))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCanStop(a, b, true))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkCanStop(a, b, false)).contains("AccessDenied")).isTrue();
    }

    @Test
    void reportRange() {
        LocalDate d = LocalDate.of(2026, 12, 1);
        assertThat(msg(() -> WhseLabourRules.checkRange(d, d))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkRange(d, d.plusDays(91)))).isNull();
        assertThat(msg(() -> WhseLabourRules.checkRange(d, d.plusDays(92))).contains("at most 92")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkRange(d, d.minusDays(1))).contains("before")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkRange(null, d)).contains("from and a to")).isTrue();
        assertThat(msg(() -> WhseLabourRules.checkRange(d, null)).contains("from and a to")).isTrue();
    }

    @Test
    void minutesAndZone() {
        assertThat(WhseLabourRules.minutes(at("2026-12-23T08:00:00Z"), at("2026-12-23T08:59:59Z")) == 59).isTrue();
        assertThat(WhseLabourRules.minutes(at("2026-12-23T08:00:00Z"), at("2026-12-23T10:00:00Z")) == 120).isTrue();
        assertThat(WhseLabourRules.minutes(at("2026-12-23T10:00:00Z"), at("2026-12-23T08:00:00Z")) == 0).isTrue();
        assertThat(WhseLabourRules.zone(null).getId().equals("Africa/Johannesburg")).isTrue();
        assertThat(WhseLabourRules.zone("  ").getId().equals("Africa/Johannesburg")).isTrue();
        assertThat(WhseLabourRules.zone(" Europe/London ").getId().equals("Europe/London")).isTrue();
        assertThat(msg(() -> WhseLabourRules.zone("Mars/Base")).contains("not known")).isTrue();
    }

    @Test
    void timerSplitsAcrossDays() {
        // 21:00 to 03:00 in Johannesburg (UTC+2): 3 hours on the 22nd, 3 on the 23rd
        Map<LocalDate, Long> m = WhseLabourRules.secondsPerDay(at("2026-12-22T19:00:00Z"), at("2026-12-23T01:00:00Z"), SA);
        assertThat(m.size() == 2).isTrue();
        assertThat(m.get(LocalDate.of(2026, 12, 22)) == 3 * 3600).isTrue();
        assertThat(m.get(LocalDate.of(2026, 12, 23)) == 3 * 3600).isTrue();
        // one day only
        Map<LocalDate, Long> one = WhseLabourRules.secondsPerDay(at("2026-12-23T06:00:00Z"), at("2026-12-23T09:30:00Z"), SA);
        assertThat(one.size() == 1 && one.get(LocalDate.of(2026, 12, 23)) == 3 * 3600 + 1800).isTrue();
        // the zone decides the day: the same span in UTC is one day
        Map<LocalDate, Long> utc = WhseLabourRules.secondsPerDay(at("2026-12-22T19:00:00Z"), at("2026-12-23T01:00:00Z"), ZoneId.of("UTC"));
        assertThat(utc.size() == 2 && utc.get(LocalDate.of(2026, 12, 22)) == 5 * 3600).isTrue();
        // three days
        Map<LocalDate, Long> three = WhseLabourRules.secondsPerDay(at("2026-12-21T21:00:00Z"), at("2026-12-23T21:00:00Z"), ZoneId.of("UTC"));
        assertThat(three.size() == 3 && three.get(LocalDate.of(2026, 12, 22)) == 86400).isTrue();
        // an empty or backwards timer has nothing
        assertThat(WhseLabourRules.secondsPerDay(at("2026-12-23T06:00:00Z"), at("2026-12-23T06:00:00Z"), SA).isEmpty()).isTrue();
        assertThat(WhseLabourRules.secondsPerDay(at("2026-12-23T07:00:00Z"), at("2026-12-23T06:00:00Z"), SA).isEmpty()).isTrue();
    }

    @Test
    void migration() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1497__warehousing_labour.sql"));
        assertThat(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS uq_whse_labour_one_running ON whse_labour_timers (tenant_id, user_id) WHERE ended_at IS NULL")).isTrue();
        assertThat(sql.contains("CHECK (ended_at IS NULL OR ended_at >= started_at)")).isTrue();
        assertThat(sql.contains("minutes <> 0 AND minutes BETWEEN -1440 AND 1440")).isTrue();
        for (String t : WhseLabourRules.TASK_TYPES) assertThat(sql.contains("'" + t + "'")).isTrue();
        assertThat(sql.contains("REFERENCES whse_warehouses (id)")).isTrue();
        assertThat(sql.toUpperCase().contains("DROP ") || sql.toUpperCase().contains("ALTER ")).isFalse();
    }

    @Test
    void serviceWiring() throws Exception {
        String s = strip(read("application/internal/WhseLabourService.java"));
        String start = method(s, "public Timer start(", "public Timer stop(");
        assertThat(start.contains("WhseLabourRules.checkTaskType(taskType)")).isTrue();
        assertThat(start.contains("if (mine(tenantId, actor) != null) throw new IllegalStateException(\"You already have a timer running. Stop it first.\")")).isTrue();
        assertThat(start.contains("catch (DuplicateKeyException e)")).isTrue();
        assertThat(start.contains("\"WHSE_LABOUR_STARTED\"")).isTrue();
        assertThat(start.contains("actor == null")).isTrue();
        String stop = method(s, "public Timer stop(", "public UUID correct(");
        assertThat(stop.contains("FOR UPDATE")).isTrue();
        assertThat(stop.contains("WhseLabourRules.checkCanStop((UUID) cur.get(0)[0], actor, manager)")).isTrue();
        assertThat(stop.contains("if (cur.get(0)[1] != null) throw new IllegalStateException(\"This timer has already been stopped.\")")).isTrue();
        assertThat(stop.contains("UPDATE whse_labour_timers SET ended_at = now(), stopped_by = ?")).isTrue();
        assertThat(stop.contains("\"WHSE_LABOUR_STOPPED\"")).isTrue();
        String corr = method(s, "public UUID correct(", "public Report report(");
        for (String c : new String[]{"checkTaskType(taskType)", "checkCorrectionMinutes(minutes)", "checkReason(reason)", "checkCorrectionDate(date,", "FROM users WHERE id = ? AND tenant_id = ?", "INSERT INTO whse_labour_corrections", "\"WHSE_LABOUR_CORRECTED\"", "actor == null"})
            assertThat(corr.contains(c)).isTrue();
        assertThat(corr.contains("UPDATE whse_labour_timers")).isFalse(); // closed timers are never edited
        String rep = method(s, "public Report report(", "private static String key(");
        assertThat(rep.contains("WhseLabourRules.checkRange(from, to)")).isTrue();
        assertThat(rep.contains("t.started_at < ? AND coalesce(t.ended_at, now()) > ?")).isTrue();
        assertThat(rep.contains("e.getKey().isBefore(from) || e.getKey().isAfter(to)")).isTrue();
        assertThat(rep.contains("seconds.getOrDefault(k, 0L) / 60")).isTrue();
        assertThat(rep.contains("tm + cm")).isTrue();
        assertThat(rep.contains("x.endedAt() == null ? now : x.endedAt()")).isTrue();
        assertThat(count(rep, "AND t.user_id = ?") == 2).isTrue();
        assertThat(count(rep, "AND c.user_id = ?") == 1).isTrue();
        assertThat(count(rep, "if (onlyUser != null) {") == 3).isTrue();
        assertThat(count(rep, "if (warehouseId != null) {") == 3).isTrue();
        assertThat(count(rep, "AND t.warehouse_id = ?") == 2).isTrue();
        assertThat(count(rep, "AND c.warehouse_id = ?") == 1).isTrue();
        assertThat(rep.contains("t.ended_at IS NULL")).isTrue();
        assertThat(rep.contains("c.work_date BETWEEN ? AND ?")).isTrue();
    }

    @Test
    void controllerWiring() throws Exception {
        String c = strip(read("api/WhseLabourController.java"));
        assertThat(c.contains("@RequestMapping(\"/api/v1/warehousing/labour\")")).isTrue();
        assertThat(c.split("featureGuard.requireModule\\(\"warehousing\"\\)", -1).length - 1 == 7).isTrue();
        assertThat(c.contains("WORKER = \"hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_PICK_PACK','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("MANAGER = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        String all = method(c, "@GetMapping(\"/report\")", "@GetMapping(\"/workers\")");
        assertThat(all.contains("@PreAuthorize(MANAGER)")).isTrue();
        assertThat(all.contains("warehouseId, null)")).isTrue();
        String mine = method(c, "@GetMapping(\"/report/mine\")", "@GetMapping(\"/report\")");
        assertThat(mine.contains("@PreAuthorize(WORKER)")).isTrue();
        assertThat(mine.contains("null, TenantContext.getCurrentUserId())")).isTrue();
        assertThat(method(c, "@PostMapping(\"/corrections\")", "}\n}").contains("@PreAuthorize(MANAGER)")).isTrue();
        String stop = method(c, "@PostMapping(\"/{timerId}/stop\")", "@GetMapping(\"/report/mine\")");
        assertThat(stop.contains("@PreAuthorize(WORKER)")).isTrue();
        assertThat(stop.contains("WAREHOUSING_MANAGE") && stop.contains("WAREHOUSING_ADMIN")).isTrue();
        assertThat(stop.contains("TenantContext.getCurrentUserId(), manager)")).isTrue();
        assertThat(method(c, "@PostMapping(\"/start\")", "@PostMapping(\"/{timerId}/stop\")").contains("@PreAuthorize(WORKER)")).isTrue();
        assertThat(method(c, "@GetMapping(\"/mine\")", "@PostMapping(\"/start\")").contains("@PreAuthorize(WORKER)")).isTrue();
    }

    @Test
    void aWorkerIsListedByNameAndNeverByEmail() {
        assertThat(WhseLabourRules.workerName("Thandi", "Nkosi")).isEqualTo("Thandi Nkosi");
        assertThat(WhseLabourRules.workerName("  Thandi ", " Nkosi  ")).isEqualTo("Thandi Nkosi");
        assertThat(WhseLabourRules.workerName("Thandi", null)).isEqualTo("Thandi");
        assertThat(WhseLabourRules.workerName(null, "Nkosi")).isEqualTo("Nkosi");
        assertThat(WhseLabourRules.workerName(" ", "")).isEqualTo("Unnamed user");
        assertThat(WhseLabourRules.workerName(null, null)).isEqualTo("Unnamed user");
    }

    @Test
    void theWorkerListIsForManagersOnlyAndHoldsNamesOfThisPracticesActiveUsers() throws Exception {
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/api/WhseLabourController.java"));
        int at = c.indexOf("@GetMapping(\"/workers\")");
        assertThat(at >= 0).isTrue();
        String m = c.substring(at, c.indexOf("@PostMapping(\"/corrections\")"));
        assertThat(m.contains("@PreAuthorize(MANAGER)")).isTrue();
        assertThat(m.contains("featureGuard.requireModule(\"warehousing\")")).isTrue();
        assertThat(m.contains("TenantContext.getTenantIdAsObject()")).isTrue();
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/application/internal/WhseLabourService.java"));
        String w = s.substring(s.indexOf("public List<Worker> workers("), s.indexOf("/** Hours per worker, task type and day."));
        assertThat(w.contains("WHERE tenant_id = ? AND status = 'ACTIVE'")).isTrue();
        assertThat(w.contains("email")).isFalse();
        assertThat(w.contains("password")).isFalse();
        assertThat(s.contains("public record Worker(UUID id, String name) {}")).isTrue();
    }
}
