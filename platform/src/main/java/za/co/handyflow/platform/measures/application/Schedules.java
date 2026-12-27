package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.measures.application.Recipients.Someone;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Reports that come by themselves. Each person on the list gets a file of their own, made with the rights and the branches that they have on that day. Somebody who lost the
 * right, left the company or is suspended gets nothing, and the schedule says so.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Schedules {

    public enum Frequency { DAILY, WEEKLY, MONTHLY }

    /** @param lastResult SENT, NO_RIGHT, NOT_ACTIVE or NOT_ON_PLAN; null before the first time */
    public record Person(UUID id, String name, String lastResult, Instant lastAt) {}
    public record Schedule(UUID id, String name, String measure, String period, UUID unitId, String unit, Frequency frequency, int day, boolean active, LocalDate nextRun, Instant lastRun, String madeBy, boolean mine, List<Person> people) {}
    /** @param day weekly: 1 (Monday) to 7; monthly: 1 to 28. @param people IDs; empty means the person who asks */
    public record Save(String name, String measure, String period, UUID unit, Frequency frequency, Integer day, Boolean active, List<UUID> people) {}

    /** May send reports to others and change everybody's schedules. */
    static final String MANAGE = "SETTINGS_MANAGE";
    static final int MOST = 20, MOST_PEOPLE = 50;
    /** Not before this hour of the company's own day, so that yesterday is complete and it is there before work. */
    static final int FROM_HOUR = 5;

    private final JdbcTemplate jdbc;
    private final Catalogue catalogue;
    private final Reports reports;
    private final Recipients people;
    private final BusinessCalendar calendar;
    private final Clock clock;
    private final PlatformTransactionManager transactions;

    @Autowired(required = false)
    private SchedulerLease lease;

    /** Those this person made or receives; all of them for somebody who manages the settings. */
    @Transactional(readOnly = true)
    public List<Schedule> list(Viewer who) {
        String mine = who.has(MANAGE) ? "" : " AND (s.created_by = ? OR EXISTS (SELECT 1 FROM measure_schedule_people p WHERE p.schedule_id = s.id AND p.user_id = ?))";
        Object[] args = who.has(MANAGE) ? new Object[]{who.tenant().getValue()} : new Object[]{who.tenant().getValue(), who.person(), who.person()};
        return read(who, "WHERE s.tenant_id = ?" + mine + " ORDER BY s.name, s.id", args);
    }

    @Transactional(readOnly = true)
    public Schedule one(Viewer who, UUID id) { return list(who).stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow(Schedules::missing); }

    /** Who could be chosen: active people with the right to this measure. */
    @Transactional(readOnly = true)
    public List<Person> candidates(Viewer who, String measure) {
        Measure m = catalogue.require(who, measure);
        if (!who.has(MANAGE)) return List.of();
        return people.who(who.tenant(), m.rights()).stream().map(p -> new Person(p.id(), p.name(), null, null)).toList();
    }

    @Transactional
    public Schedule add(Viewer who, Save s) {
        if (who.person() == null) throw new HandyFlowException("Schedules are made by people of the company.", HttpStatus.FORBIDDEN, "FORBIDDEN");
        Integer has = jdbc.queryForObject("SELECT count(*) FROM measure_schedules WHERE tenant_id = ? AND created_by = ?", Integer.class, who.tenant().getValue(), who.person());
        if (has != null && has >= MOST) throw new HandyFlowException("You have " + MOST + " schedules already. Remove one first.", HttpStatus.CONFLICT, "LIMIT_REACHED");
        Set<UUID> to = check(who, s, null);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO measure_schedules (id, tenant_id, name, measure_key, period, org_unit_id, frequency, run_day, active, next_run_on, created_by, created_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, who.tenant().getValue(), s.name().trim(), s.measure(), Periods.of(s.period()).name(), s.unit(), s.frequency().name(), day(s), !Boolean.FALSE.equals(s.active()), next(s.frequency(), day(s), calendar.today(who.tenant())), who.person(),
                people.one(who.tenant(), who.person()).map(Someone::name).orElse(null));
        put(who.tenant(), id, to);
        return one(who, id);
    }

    @Transactional
    public Schedule change(Viewer who, UUID id, Save s) {
        Schedule was = mayChange(who, id);
        Set<UUID> to = check(who, s, was);
        jdbc.update("UPDATE measure_schedules SET name = ?, measure_key = ?, period = ?, org_unit_id = ?, frequency = ?, run_day = ?, active = ?, next_run_on = ? WHERE id = ? AND tenant_id = ?",
                s.name().trim(), s.measure(), Periods.of(s.period()).name(), s.unit(), s.frequency().name(), day(s), !Boolean.FALSE.equals(s.active()), next(s.frequency(), day(s), calendar.today(who.tenant())), id, who.tenant().getValue());
        put(who.tenant(), id, to);
        return one(who, id);
    }

    @Transactional
    public void remove(Viewer who, UUID id) {
        mayChange(who, id);
        jdbc.update("DELETE FROM measure_schedules WHERE id = ? AND tenant_id = ?", id, who.tenant().getValue());
    }

    /** Anybody can stop getting a report that somebody else sends them. */
    @Transactional
    public void leave(Viewer who, UUID id) {
        one(who, id);
        jdbc.update("DELETE FROM measure_schedule_people WHERE schedule_id = ? AND tenant_id = ? AND user_id = ?", id, who.tenant().getValue(), who.person());
    }

    private Schedule mayChange(Viewer who, UUID id) {
        Schedule s = one(who, id);
        if (!s.mine() && !who.has(MANAGE)) throw new AccessDeniedException("Only the person who made this schedule can change it");
        return s;
    }

    private Set<UUID> check(Viewer who, Save s, Schedule was) {
        if (s.name() == null || s.name().isBlank() || s.name().trim().length() > 150) throw Periods.refuse("Give the schedule a name of at most 150 letters.");
        if (s.frequency() == null) throw Periods.refuse("Choose how often it should come.");
        int day = day(s);
        if (day < 1 || day > (s.frequency() == Frequency.WEEKLY ? 7 : 28)) throw Periods.refuse(s.frequency() == Frequency.WEEKLY ? "Choose a day of the week." : "Choose a day from 1 to 28.");
        Periods.of(s.period());
        Measure m = catalogue.require(who, s.measure());
        catalogue.unit(who, s.unit());
        Catalogue.Cover cover = catalogue.cover(who, m, s.unit());
        if (cover.none()) throw new HandyFlowException(cover.why() + ".", HttpStatus.UNPROCESSABLE_ENTITY, "NOT_FOR_BRANCH");
        Set<UUID> to = new LinkedHashSet<>(s.people() == null || s.people().isEmpty() ? List.of(who.person()) : s.people());
        if (to.size() > MOST_PEOPLE) throw Periods.refuse("Choose at most " + MOST_PEOPLE + " people.");
        Set<UUID> already = was == null ? Set.of() : was.people().stream().map(Person::id).collect(java.util.stream.Collectors.toSet());
        for (UUID p : to) {
            if (p.equals(who.person())) continue;
            if (!who.has(MANAGE)) throw new AccessDeniedException("You can only send reports to yourself");
            Someone x = people.one(who.tenant(), p).orElseThrow(() -> new HandyFlowException("Person not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
            if (!already.contains(p) && !(x.active() && m.allowed(x.held()))) throw Periods.refuse(x.name() + " may not see " + m.name + ".");
        }
        return to;
    }

    private static int day(Save s) { return s.frequency() == Frequency.DAILY || s.day() == null ? 1 : s.day(); }

    private void put(TenantId tenant, UUID id, Set<UUID> to) {
        jdbc.update("DELETE FROM measure_schedule_people WHERE schedule_id = ? AND tenant_id = ? AND NOT user_id = ANY(CAST(? AS uuid[]))", id, tenant.getValue(), MeasureSql.array(to));
        for (UUID p : to) jdbc.update("INSERT INTO measure_schedule_people (schedule_id, tenant_id, user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", id, tenant.getValue(), p);
    }

    /** The first day after this one. */
    static LocalDate next(Frequency f, int day, LocalDate after) {
        return switch (f) {
            case DAILY -> after.plusDays(1);
            case WEEKLY -> after.with(TemporalAdjusters.next(DayOfWeek.of(day)));
            case MONTHLY -> after.getDayOfMonth() < day ? after.withDayOfMonth(day) : after.plusMonths(1).withDayOfMonth(day);
        };
    }

    // ── The work ────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Writes down the reports of today; {@link Reports#makeNext} makes them. A run that was missed because the server was down is done once, not once for each missed day. */
    @Scheduled(cron = "0 7,37 * * * *", zone = "Africa/Johannesburg")
    public void run() { SchedulerLease.run(lease, "measures.Schedules.run", Duration.ofMinutes(25), this::runNow); }

    void runNow() {
        record Due(UUID id, UUID tenant) {}
        for (Due d : jdbc.query("SELECT id, tenant_id FROM measure_schedules WHERE active AND next_run_on <= CAST(now() + interval '1 day' AS date) ORDER BY next_run_on, id", (rs, i) -> new Due(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class))))
            try { TenantSession.company(d.tenant(), () -> runOne(d.id(), TenantId.of(d.tenant()))); }
            catch (RuntimeException e) { log.error("[Schedules] {} did not run: {}", d.id(), e.toString(), e); }
    }

    private void runOne(UUID id, TenantId tenant) {
        LocalDate today = calendar.today(tenant);
        if (clock.instant().atZone(calendar.zone(tenant)).getHour() < FROM_HOUR) return;
        new TransactionTemplate(transactions).executeWithoutResult(t -> {
            record Row(String measure, String period, UUID unit, Frequency frequency, int day) {}
            List<Row> found = jdbc.query("SELECT measure_key, period, org_unit_id, frequency, run_day FROM measure_schedules WHERE id = ? AND active AND next_run_on <= ? FOR UPDATE",
                    (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), Frequency.valueOf(rs.getString(4)), rs.getInt(5)), id, today);
            if (found.isEmpty()) return;
            Row s = found.get(0);
            for (UUID p : jdbc.queryForList("SELECT user_id FROM measure_schedule_people WHERE schedule_id = ?", UUID.class, id))
                jdbc.update("UPDATE measure_schedule_people SET last_result = ?, last_at = now() WHERE schedule_id = ? AND user_id = ?", give(tenant, p, id, s.measure(), s.period(), s.unit(), today), id, p);
            jdbc.update("UPDATE measure_schedules SET next_run_on = ?, last_run_at = now() WHERE id = ?", next(s.frequency(), s.day(), today), id);
        });
    }

    /** For one person, with what they may see today. The report itself asks once more when it is made. */
    private String give(TenantId tenant, UUID person, UUID schedule, String key, String period, UUID unit, LocalDate today) {
        Someone p = people.one(tenant, person).orElse(null);
        if (p == null || !p.active()) return "NOT_ACTIVE";
        Viewer who = p.at(tenant);
        try {
            Measure m = catalogue.require(who, key);
            if (catalogue.cover(who, m, catalogue.unit(who, unit)).none()) return "NO_RIGHT";
            Periods.Range r = Periods.of(period).on(today, false);
            reports.write(tenant, person, schedule, m, new Reports.Wanted(key, r.from(), r.to(), r.label(), unit, null));
            return "SENT";
        } catch (AccessDeniedException e) { return "NO_RIGHT"; }
        catch (HandyFlowException e) { return "MODULE_NOT_OPEN".equals(e.getErrorCode()) ? "NOT_ON_PLAN" : "NO_RIGHT"; }
    }

    // ── Reading ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private List<Schedule> read(Viewer who, String where, Object... args) {
        return jdbc.query("SELECT s.*, o.name AS unit_name FROM measure_schedules s LEFT JOIN org_units o ON o.id = s.org_unit_id " + where, (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new Schedule(id, rs.getString("name"), rs.getString("measure_key"), rs.getString("period"), rs.getObject("org_unit_id", UUID.class), rs.getString("unit_name"), Frequency.valueOf(rs.getString("frequency")), rs.getInt("run_day"), rs.getBoolean("active"),
                    rs.getObject("next_run_on", LocalDate.class), Reports.at(rs.getTimestamp("last_run_at")), rs.getString("created_name"), rs.getObject("created_by", UUID.class).equals(who.person()), List.of());
        }, args).stream().map(s -> new Schedule(s.id(), s.name(), s.measure(), s.period(), s.unitId(), s.unit(), s.frequency(), s.day(), s.active(), s.nextRun(), s.lastRun(), s.madeBy(), s.mine(),
                jdbc.query("SELECT p.user_id, COALESCE(NULLIF(TRIM(concat_ws(' ', u.first_name, u.last_name)), ''), u.email), p.last_result, p.last_at FROM measure_schedule_people p JOIN users u ON u.id = p.user_id WHERE p.schedule_id = ? ORDER BY 2",
                        (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), Reports.at(rs.getTimestamp(4))), s.id()))).toList();
    }

    private static HandyFlowException missing() { return new HandyFlowException("Schedule not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
