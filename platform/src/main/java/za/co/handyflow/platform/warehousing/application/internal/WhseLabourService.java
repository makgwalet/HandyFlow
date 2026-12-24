package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Warehouse labour time (0992). A worker starts and stops a timer against a task type; one running timer per worker.
 * A closed timer is never edited: a supervisor adds a correction with a reason. Hours only: no pay, rates or targets.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseLabourService {

    private final JdbcTemplate jdbc;

    public record Timer(UUID id, UUID userId, String userName, UUID warehouseId, String warehouseCode, String taskType, Instant startedAt, Instant endedAt) {}
    public record Row(LocalDate date, UUID userId, String userName, String taskType, long timerMinutes, long correctionMinutes, long totalMinutes) {}
    public record Worker(UUID id, String name) {}
    public record Report(LocalDate from, LocalDate to, String zone, List<Row> rows, List<Timer> running) {}

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'WHSE_LABOUR', ?, ?::jsonb)",
                tenant, actor, name, action, itemId, json);
    }

    private static final String TIMER_SELECT = """
            SELECT t.id, t.user_id, trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')), t.warehouse_id, w.code, t.task_type, t.started_at, t.ended_at
              FROM whse_labour_timers t
              JOIN whse_warehouses w ON w.id = t.warehouse_id AND w.tenant_id = t.tenant_id
              LEFT JOIN users u ON u.id = t.user_id""";

    private static Timer timer(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Timestamp e = rs.getTimestamp(8);
        return new Timer(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                rs.getString(6), rs.getTimestamp(7).toInstant(), e == null ? null : e.toInstant());
    }

    /** The worker's running timer, or null. */
    @Transactional(readOnly = true)
    public Timer mine(TenantId tenantId, UUID user) {
        List<Timer> l = jdbc.query(TIMER_SELECT + " WHERE t.tenant_id = ? AND t.user_id = ? AND t.ended_at IS NULL", WhseLabourService::timer, tenantId.getValue(), user);
        return l.isEmpty() ? null : l.get(0);
    }

    @Transactional
    public Timer start(TenantId tenantId, UUID warehouseId, String taskType, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        UUID t = tenantId.getValue();
        String type = WhseLabourRules.checkTaskType(taskType);
        Integer w = jdbc.queryForObject("SELECT count(*) FROM whse_warehouses WHERE id = ? AND tenant_id = ?", Integer.class, warehouseId, t);
        if (w == null || w == 0) throw new ResourceNotFoundException("Warehouse", String.valueOf(warehouseId));
        if (mine(tenantId, actor) != null) throw new IllegalStateException("You already have a timer running. Stop it first.");
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO whse_labour_timers (id, tenant_id, warehouse_id, user_id, task_type) VALUES (?, ?, ?, ?, ?)", id, t, warehouseId, actor, type);
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("You already have a timer running. Stop it first.");
        }
        audit(t, actor, "WHSE_LABOUR_STARTED", id, "{\"taskType\":\"" + type + "\"}");
        log.info("[Warehousing] WHSE_LABOUR_STARTED tenant={} by={} timer={}", t, actor, id);
        return jdbc.query(TIMER_SELECT + " WHERE t.id = ? AND t.tenant_id = ?", WhseLabourService::timer, id, t).get(0);
    }

    /** Stops a timer: the worker's own, or any worker's when the caller is a manager. */
    @Transactional
    public Timer stop(TenantId tenantId, UUID timerId, UUID actor, boolean manager) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        UUID t = tenantId.getValue();
        List<Object[]> cur = jdbc.query("SELECT user_id, ended_at FROM whse_labour_timers WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getTimestamp(2)}, timerId, t);
        if (cur.isEmpty()) throw new ResourceNotFoundException("Timer", String.valueOf(timerId));
        WhseLabourRules.checkCanStop((UUID) cur.get(0)[0], actor, manager);
        if (cur.get(0)[1] != null) throw new IllegalStateException("This timer has already been stopped.");
        jdbc.update("UPDATE whse_labour_timers SET ended_at = now(), stopped_by = ? WHERE id = ? AND tenant_id = ?", actor, timerId, t);
        audit(t, actor, "WHSE_LABOUR_STOPPED", timerId, "{\"owner\":\"" + cur.get(0)[0] + "\"}");
        log.info("[Warehousing] WHSE_LABOUR_STOPPED tenant={} by={} timer={}", t, actor, timerId);
        return jdbc.query(TIMER_SELECT + " WHERE t.id = ? AND t.tenant_id = ?", WhseLabourService::timer, timerId, t).get(0);
    }

    /** A supervisor's correction to one worker's time for a day and task type. Plus or minus minutes, with a reason. */
    @Transactional
    public UUID correct(TenantId tenantId, UUID warehouseId, UUID worker, LocalDate date, String taskType, Integer minutes, String reason, String zoneId, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        UUID t = tenantId.getValue();
        String type = WhseLabourRules.checkTaskType(taskType);
        WhseLabourRules.checkCorrectionMinutes(minutes);
        String why = WhseLabourRules.checkReason(reason);
        WhseLabourRules.checkCorrectionDate(date, LocalDate.now(WhseLabourRules.zone(zoneId)));
        if (worker == null) throw new IllegalArgumentException("Say whose time this is.");
        Integer w = jdbc.queryForObject("SELECT count(*) FROM whse_warehouses WHERE id = ? AND tenant_id = ?", Integer.class, warehouseId, t);
        if (w == null || w == 0) throw new ResourceNotFoundException("Warehouse", String.valueOf(warehouseId));
        Integer u = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, worker, t);
        if (u == null || u == 0) throw new ResourceNotFoundException("User", String.valueOf(worker));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO whse_labour_corrections (id, tenant_id, warehouse_id, user_id, work_date, task_type, minutes, reason, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, t, warehouseId, worker, java.sql.Date.valueOf(date), type, minutes, why, actor);
        audit(t, actor, "WHSE_LABOUR_CORRECTED", id, "{\"worker\":\"" + worker + "\",\"date\":\"" + date + "\",\"taskType\":\"" + type + "\",\"minutes\":" + minutes + "}");
        log.info("[Warehousing] WHSE_LABOUR_CORRECTED tenant={} by={} correction={}", t, actor, id);
        return id;
    }

    /**
     * The practice's active users, by name only, so a supervisor can correct time for someone who has none that day. Names, no email
     * addresses or other details.
     */
    @Transactional(readOnly = true)
    public List<Worker> workers(TenantId tenantId) {
        return jdbc.query("SELECT id, first_name, last_name FROM users WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY lower(first_name), lower(last_name), id",
                (rs, i) -> new Worker((UUID) rs.getObject(1), WhseLabourRules.workerName(rs.getString(2), rs.getString(3))), tenantId.getValue());
    }

    /** Hours per worker, task type and day. `onlyUser` limits it to one worker (a worker's own view). */
    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, LocalDate from, LocalDate to, String zoneId, UUID warehouseId, UUID onlyUser) {
        WhseLabourRules.checkRange(from, to);
        UUID t = tenantId.getValue();
        ZoneId zone = WhseLabourRules.zone(zoneId);
        Instant fromAt = from.atStartOfDay(zone).toInstant();
        Instant toAt = to.plusDays(1).atStartOfDay(zone).toInstant();
        Instant now = Instant.now();
        StringBuilder where = new StringBuilder(" WHERE t.tenant_id = ? AND t.started_at < ? AND coalesce(t.ended_at, now()) > ?");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(toAt), Timestamp.from(fromAt)));
        if (warehouseId != null) { where.append(" AND t.warehouse_id = ?"); args.add(warehouseId); }
        if (onlyUser != null) { where.append(" AND t.user_id = ?"); args.add(onlyUser); }
        List<Timer> timers = jdbc.query(TIMER_SELECT + where, WhseLabourService::timer, args.toArray());

        Map<String, Long> seconds = new TreeMap<>();
        Map<String, String> names = new TreeMap<>();
        for (Timer x : timers) {
            names.put(x.userId().toString(), x.userName());
            for (Map.Entry<LocalDate, Long> e : WhseLabourRules.secondsPerDay(x.startedAt(), x.endedAt() == null ? now : x.endedAt(), zone).entrySet()) {
                if (e.getKey().isBefore(from) || e.getKey().isAfter(to)) continue;
                seconds.merge(key(e.getKey(), x.userId(), x.taskType()), e.getValue(), Long::sum);
            }
        }
        StringBuilder cw = new StringBuilder(" WHERE c.tenant_id = ? AND c.work_date BETWEEN ? AND ?");
        List<Object> ca = new ArrayList<>(List.of(t, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to)));
        if (warehouseId != null) { cw.append(" AND c.warehouse_id = ?"); ca.add(warehouseId); }
        if (onlyUser != null) { cw.append(" AND c.user_id = ?"); ca.add(onlyUser); }
        Map<String, Long> corr = new TreeMap<>();
        jdbc.query("""
                SELECT c.work_date, c.user_id, c.task_type, c.minutes, trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, ''))
                  FROM whse_labour_corrections c LEFT JOIN users u ON u.id = c.user_id""" + cw, rs -> {
            UUID uid = rs.getObject(2, UUID.class);
            names.putIfAbsent(uid.toString(), rs.getString(5));
            corr.merge(key(rs.getDate(1).toLocalDate(), uid, rs.getString(3)), (long) rs.getInt(4), Long::sum);
        }, ca.toArray());

        java.util.Set<String> all = new java.util.TreeSet<>(seconds.keySet());
        all.addAll(corr.keySet());
        List<Row> rows = new ArrayList<>();
        for (String k : all) {
            String[] p = k.split("\\|");
            long tm = seconds.getOrDefault(k, 0L) / 60, cm = corr.getOrDefault(k, 0L);
            rows.add(new Row(LocalDate.parse(p[0]), UUID.fromString(p[1]), names.get(p[1]), p[2], tm, cm, tm + cm));
        }
        rows.sort(Comparator.comparing(Row::date).thenComparing(r -> r.userName() == null ? "" : r.userName()).thenComparing(Row::taskType));

        StringBuilder rw = new StringBuilder(" WHERE t.tenant_id = ? AND t.ended_at IS NULL");
        List<Object> ra = new ArrayList<>(List.of(t));
        if (warehouseId != null) { rw.append(" AND t.warehouse_id = ?"); ra.add(warehouseId); }
        if (onlyUser != null) { rw.append(" AND t.user_id = ?"); ra.add(onlyUser); }
        List<Timer> running = jdbc.query(TIMER_SELECT + rw + " ORDER BY t.started_at", WhseLabourService::timer, ra.toArray());
        return new Report(from, to, zone.getId(), rows, running);
    }

    private static String key(LocalDate d, UUID user, String task) { return d + "|" + user + "|" + task; }
}
