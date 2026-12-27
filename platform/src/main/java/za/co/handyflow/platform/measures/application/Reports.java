package za.co.handyflow.platform.measures.application;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.measures.application.MeasureSql.Ask;
import za.co.handyflow.platform.measures.application.Recipients.Someone;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.CsvCell;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Column;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The records behind a measure as a CSV file. A short one is made while the person waits. One of more than {@link #AT_ONCE} records, or one that would take longer than
 * {@link #WAIT}, is only written down; a worker makes it, and the person gets a notice when it is ready. A file belongs to one person: it is made with the rights and the
 * branches that this person has when it is made, and those rights are asked for again when it is downloaded.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Reports {

    /** @param state WAITING, RUNNING, READY, REFUSED (the right was gone), FAILED or EXPIRED */
    public record Report(UUID id, String measure, String title, LocalDate from, LocalDate to, String unit, String part, String state, boolean scheduled, Instant askedAt, Instant finishedAt, Instant expiresAt, Long rows, Long size, String problem) {}
    /** What to make. @param unit a unit that the person picked, or null */
    public record Wanted(String measure, LocalDate from, LocalDate to, String label, UUID unit, String part) {}
    public record Download(String name, long size, List<String> parts) {
        public void to(FileStorageService store, OutputStream out) throws IOException { for (String p : parts) { out.write(store.retrieve(p)); out.flush(); } }
    }
    private record Job(UUID id, UUID tenant, UUID person, String measure, String title, LocalDate from, LocalDate to, UUID unit, String part, int tries) {}

    static final int AT_ONCE = 5_000, MOST_WAITING = 3, MOST_TRIES = 3, PART = 8 * 1024 * 1024, FETCH = 2_000;
    static final Duration WAIT = Duration.ofSeconds(10);
    private static final Duration PROBE = Duration.ofSeconds(3), IN_BACKGROUND = Duration.ofMinutes(30), KEPT = Duration.ofDays(7), LINK_LIVES = Duration.ofMinutes(5);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String READ = "SELECT r.*, o.name AS unit_name FROM measure_reports r LEFT JOIN org_units o ON o.id = r.org_unit_id ";

    private final JdbcTemplate jdbc;
    private final Catalogue catalogue;
    private final Figures figures;
    private final Records records;
    private final Recipients people;
    private final FileStorageService store;
    private final NotificationService notices;

    @Autowired(required = false)
    private SchedulerLease lease;

    /** Its own thread, so that the other jobs do not wait for a long report. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "measure-reports"); t.setDaemon(true); return t; });
    private final AtomicBoolean working = new AtomicBoolean();

    // ── Asking ──────────────────────────────────────────────────────────────────────────────────────────────────────

    /** @return READY when it was short enough to make at once, else WAITING */
    public Report ask(Viewer who, Wanted w) {
        if (who.person() == null) throw new HandyFlowException("Reports are made for people of the company.", HttpStatus.FORBIDDEN, "FORBIDDEN");
        Measure m = catalogue.require(who, w.measure());
        Catalogue.Cover cover = catalogue.cover(who, m, catalogue.unit(who, w.unit()));
        if (cover.none()) throw new HandyFlowException(cover.why() + ".", HttpStatus.UNPROCESSABLE_ENTITY, "NOT_FOR_BRANCH");
        Integer busy = jdbc.queryForObject("SELECT count(*) FROM measure_reports WHERE tenant_id = ? AND person_id = ? AND state IN ('WAITING', 'RUNNING')", Integer.class, who.tenant().getValue(), who.person());
        if (busy != null && busy >= MOST_WAITING) throw new HandyFlowException("Three of your reports are still being made. Ask again when one is ready.", HttpStatus.TOO_MANY_REQUESTS, "LIMIT_REACHED");
        UUID id = write(who.tenant(), who.person(), null, m, w);
        if (isShort(m, figures.ask(who, m, w.from(), w.to(), cover), w.part())) {
            jdbc.update("UPDATE measure_reports SET state = 'RUNNING', started_at = now(), tries = 1 WHERE id = ?", id);
            try { make(job(id), WAIT, false); }
            catch (RuntimeException e) {
                if (!Figures.tooSlow(e)) log.warn("[Reports] {} was not made at once and goes to the background: {}", id, e.toString());
                dropParts(id);
                jdbc.update("UPDATE measure_reports SET state = 'WAITING', tries = 0 WHERE id = ?", id);
            }
        }
        return one(who, id);
    }

    UUID write(TenantId tenant, UUID person, UUID schedule, Measure m, Wanted w) {
        UUID id = UUID.randomUUID();
        boolean now = m.period() == Measure.Period.NOW;
        LocalDate today = figures.today(new Viewer(tenant, person, java.util.Set.of()));
        String part = w.part() == null || w.part().isBlank() ? null : w.part().length() > 200 ? w.part().substring(0, 200) : w.part();
        jdbc.update("INSERT INTO measure_reports (id, tenant_id, person_id, schedule_id, measure_key, title, from_day, to_day, org_unit_id, part) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenant.getValue(), person, schedule, m.key, m.name + (part == null ? "" : ", " + part), now ? today : w.from(), now ? today : w.to(), w.unit(), part);
        return id;
    }

    /** Counts to one more than the limit and then stops, so asking costs the same for ten thousand records and for ten million. */
    private boolean isShort(Measure m, Ask ask, String part) {
        if (m.list() != null) return true;
        MeasureSql r = Records.select(m, ask, part);
        try {
            Integer n = figures.within(PROBE, () -> jdbc.queryForObject("SELECT count(*) FROM (" + r.sql() + " LIMIT " + (AT_ONCE + 1) + ") x", Integer.class, r.values()));
            return n != null && n <= AT_ONCE;
        } catch (DataAccessException e) {
            if (Figures.tooSlow(e)) return false;
            throw e;
        }
    }

    public List<Report> list(Viewer who) {
        return who.person() == null ? List.of() : jdbc.query(READ + "WHERE r.tenant_id = ? AND r.person_id = ? ORDER BY r.asked_at DESC LIMIT 50", (rs, i) -> report(rs), who.tenant().getValue(), who.person());
    }

    /** One of this person's own. Somebody else's does not exist for them, and neither does one of another company. */
    public Report one(Viewer who, UUID id) {
        return jdbc.query(READ + "WHERE r.tenant_id = ? AND r.person_id = ? AND r.id = ?", (rs, i) -> report(rs), who.tenant().getValue(), who.person(), id).stream().findFirst().orElseThrow(Reports::missing);
    }

    public void remove(Viewer who, UUID id) {
        Report r = one(who, id);
        if (r.state().equals("RUNNING")) throw new HandyFlowException("This report is being made now. You can remove it when it is ready.", HttpStatus.CONFLICT, "REPORT_RUNNING");
        dropParts(id);
        jdbc.update("DELETE FROM measure_reports WHERE id = ? AND state <> 'RUNNING'", id);
    }

    /** An address that a browser can download from for five minutes. The rights are asked for here, and again when the file is fetched. */
    public String link(Viewer who, UUID id) {
        Report r = one(who, id);
        catalogue.require(who, r.measure());
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        if (jdbc.update("UPDATE measure_reports SET link_hash = ?, link_until = now() + make_interval(secs => ?) WHERE id = ? AND state = 'READY' AND expires_at > now()", sha256(code), (double) LINK_LIVES.toSeconds(), id) == 0)
            throw new HandyFlowException("This report is not ready, or it was removed after seven days.", HttpStatus.CONFLICT, "REPORT_NOT_READY");
        return "/api/v1/public/measure-reports/" + code;
    }

    public Download open(String code) {
        List<Job> found = code == null || code.length() < 40 ? List.of() : TenantSession.system("measure-report-link", () -> jobs("WHERE link_hash = ? AND link_until > now() AND state = 'READY' AND expires_at > now()", sha256(code)));
        if (found.isEmpty()) throw tooOld();
        Job j = found.get(0);
        return TenantSession.company(j.tenant(), () -> {
            Optional<Someone> p = people.one(TenantId.of(j.tenant()), j.person());
            if (!mayHave(p, j)) throw tooOld();
            return jdbc.query("SELECT size_bytes FROM measure_reports WHERE id = ?", (rs, i) -> new Download(j.title().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-") + "-" + j.to() + ".csv", rs.getLong(1),
                    jdbc.queryForList("SELECT storage_key FROM measure_report_parts WHERE report_id = ? ORDER BY part", String.class, j.id())), j.id()).get(0);
        });
    }

    public FileStorageService store() { return store; }

    /** Still somebody of the company, still with the right, and the file holds nothing beyond the branches they have now. */
    private boolean mayHave(Optional<Someone> p, Job j) {
        if (p.isEmpty() || !p.get().active()) return false;
        Viewer who = p.get().at(TenantId.of(j.tenant()));
        try {
            Measure m = catalogue.require(who, j.measure());
            return !catalogue.cover(who, m, null).none() && cover(who, m).equals(jdbc.queryForObject("SELECT COALESCE(made_for, '') FROM measure_reports WHERE id = ?", String.class, j.id()));
        } catch (HandyFlowException | org.springframework.security.access.AccessDeniedException e) { return false; }
    }

    /** What the person could see, as one short text: the branches and the columns. A file is only given out while it is the same. */
    private String cover(Viewer who, Measure m) {
        java.util.Set<UUID> places = catalogue.cover(who, m, null).places();
        return sha256((places == null ? "all" : places.stream().map(UUID::toString).sorted().toList().toString()) + Records.columns(m, who).stream().map(Column::name).toList());
    }

    // ── Making ──────────────────────────────────────────────────────────────────────────────────────────────────────

    @Scheduled(fixedDelay = 10_000, initialDelay = 60_000)
    public void makeNext() {
        if (!working.compareAndSet(false, true)) return;
        worker.submit(() -> {
            try { SchedulerLease.run(lease, "measures.Reports.makeNext", Duration.ofHours(2), () -> { while (makeOne()) if (Thread.currentThread().isInterrupted()) return; }); }
            catch (RuntimeException e) { log.error("[Reports] {}", e.toString()); }
            finally { working.set(false); }
        });
    }

    /** @return whether there was one to make */
    boolean makeOne() {
        // Left behind by a server that stopped in the middle.
        jdbc.update("UPDATE measure_reports SET state = CASE WHEN tries >= ? THEN 'FAILED' ELSE 'WAITING' END, problem = CASE WHEN tries >= ? THEN 'The server stopped before it was ready' END WHERE state = 'RUNNING' AND started_at < now() - interval '1 hour'", MOST_TRIES, MOST_TRIES);
        // Whoever has none in hand comes first, so one person with three long reports does not hold up the others.
        List<UUID> next = jdbc.queryForList("UPDATE measure_reports SET state = 'RUNNING', started_at = now(), tries = tries + 1 WHERE id = (SELECT w.id FROM measure_reports w WHERE w.state = 'WAITING' ORDER BY w.tries, w.asked_at LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id", UUID.class);
        if (next.isEmpty()) return false;
        Job j = job(next.get(0));
        try { TenantSession.company(j.tenant(), () -> make(j, IN_BACKGROUND, true)); }
        catch (RuntimeException e) {
            boolean last = j.tries() >= MOST_TRIES;
            log.error("[Reports] {} failed{}: {}", j.id(), last ? " for the last time" : "", e.toString(), e);
            dropParts(j.id());
            jdbc.update("UPDATE measure_reports SET state = ?, finished_at = CASE WHEN ? THEN now() END, problem = ? WHERE id = ?", last ? "FAILED" : "WAITING", last, last ? Figures.tooSlow(e) ? "It took more than half an hour. Choose a shorter period" : "It could not be made. Try again, or tell support" : null, j.id());
            if (last) TenantSession.company(j.tenant(), () -> people.one(TenantId.of(j.tenant()), j.person()).ifPresent(p -> tell(j, p, NotificationType.MEASURE_REPORT_FAILED, "Your report could not be made: " + j.title(), "Open My reports to see why.")));
        }
        return true;
    }

    private void make(Job j, Duration most, boolean tell) {
        TenantId tenant = TenantId.of(j.tenant());
        Optional<Someone> person = people.one(tenant, j.person());
        // The rights of now, not those of when it was asked for or scheduled.
        Viewer who = person.map(p -> p.at(tenant)).orElse(null);
        Measure m;
        Catalogue.Cover cover;
        try {
            if (who == null || !person.get().active()) { refuse(j, "This person cannot sign in any more"); return; }
            m = catalogue.require(who, j.measure());
            cover = catalogue.cover(who, m, catalogue.unit(who, j.unit()));
            if (cover.none()) { refuse(j, cover.why()); return; }
        } catch (HandyFlowException | org.springframework.security.access.AccessDeniedException e) { refuse(j, "You may not see this any more"); return; }
        List<Column> columns = Records.columns(m, who);
        Ask ask = figures.ask(who, m, j.from(), j.to(), cover);
        Path file = null;
        try {
            file = Files.createTempFile("hf-report", ".csv");
            Path to = file;
            long rows = figures.within(most, () -> {
                try (BufferedWriter out = Files.newBufferedWriter(to, StandardCharsets.UTF_8)) { return csv(m, ask, columns, j.part(), out); }
                catch (IOException e) { throw new IllegalStateException(e); }
            });
            dropParts(j.id());
            int part = 0;
            try (InputStream in = Files.newInputStream(file)) {
                for (byte[] b = in.readNBytes(PART); b.length > 0; b = in.readNBytes(PART)) {
                    String key = store.store("measure-reports/" + j.tenant() + "/" + j.id(), "part-" + part + ".csv", "text/csv", b);
                    jdbc.update("INSERT INTO measure_report_parts (report_id, tenant_id, part, storage_key) VALUES (?, ?, ?, ?)", j.id(), j.tenant(), part++, key);
                }
            }
            jdbc.update("UPDATE measure_reports SET state = 'READY', finished_at = now(), expires_at = now() + make_interval(days => ?), row_count = ?, size_bytes = ?, made_for = ?, problem = NULL WHERE id = ?", (int) KEPT.toDays(), rows, Files.size(file), cover(who, m), j.id());
            if (tell) tell(j, person.get(), NotificationType.MEASURE_REPORT_READY, "Your report is ready: " + j.title(), rows + (rows == 1 ? " record" : " records") + ", from " + j.from() + " to " + j.to() + ". You can download it for seven days.");
        } catch (IOException e) { throw new IllegalStateException(e); }
        finally { if (file != null) try { Files.deleteIfExists(file); } catch (IOException e) { log.warn("[Reports] a temporary file stays behind: {}", file); } }
    }

    /** One line at a time from the database to the file, so a million records take no more memory than a thousand. */
    private long csv(Measure m, Ask ask, List<Column> columns, String part, BufferedWriter out) throws IOException {
        out.write('\uFEFF');   // so that Excel reads the letters right
        out.write(CsvCell.line(columns.stream().map(Column::label).toList()));
        long[] n = {0};
        if (m.list() != null) {
            for (Records.Line l : records.listed(m, ask, columns, part, null, Integer.MAX_VALUE)) { out.write(CsvCell.line(columns.stream().map(c -> l.values().get(c.name())).toList())); n[0]++; }
            return n[0];
        }
        MeasureSql q = Records.select(m, ask, part);
        jdbc.query(c -> {
            PreparedStatement p = c.prepareStatement(q.sql() + Records.order(m), ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
            p.setFetchSize(FETCH);
            for (int i = 0; i < q.args().size(); i++) p.setObject(i + 1, q.args().get(i));
            return p;
        }, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            java.util.ArrayList<String> cells = new java.util.ArrayList<>(columns.size());
            for (Column c : columns) cells.add(Records.say(c.shown(), rs.getObject(c.name())));
            try { out.write(CsvCell.line(cells)); } catch (IOException e) { throw new IllegalStateException(e); }
            n[0]++;
        });
        return n[0];
    }

    private void refuse(Job j, String why) { jdbc.update("UPDATE measure_reports SET state = 'REFUSED', finished_at = now(), problem = ? WHERE id = ?", why, j.id()); }

    /** The notice names the report and holds no figures: an email can be read by others. */
    private void tell(Job j, Someone p, NotificationType type, String title, String message) {
        try {
            notices.send(NotificationRequest.builder().tenantId(TenantId.of(j.tenant())).type(type).title(title).message(message).actionUrl("/reports?report=" + j.id()).sourceModule("measures").sourceEntityId(j.id().toString())
                    .recipient(Recipient.user(p.id(), p.name(), p.email(), null)).build());
        } catch (RuntimeException e) { log.error("[Reports] {} is made, but the notice failed: {}", j.id(), e.toString()); }
    }

    // ── Clearing up ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** Each night: the files older than seven days, and the lines about reports older than ninety. */
    @Scheduled(cron = "0 50 2 * * *", zone = "Africa/Johannesburg")
    public void removeOld() { SchedulerLease.run(lease, "measures.Reports.removeOld", Duration.ofMinutes(30), this::removeOldNow); }

    void removeOldNow() {
        for (UUID id : jdbc.queryForList("SELECT id FROM measure_reports WHERE state = 'READY' AND expires_at <= now()", UUID.class)) {
            dropParts(id);
            jdbc.update("UPDATE measure_reports SET state = 'EXPIRED', link_hash = NULL WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM measure_reports WHERE state IN ('EXPIRED', 'REFUSED', 'FAILED') AND asked_at < now() - interval '90 days'");
    }

    private void dropParts(UUID id) {
        for (String key : jdbc.queryForList("SELECT storage_key FROM measure_report_parts WHERE report_id = ?", String.class, id)) try { store.delete(key); } catch (IOException e) { log.warn("[Reports] a part could not be removed: {}", e.getMessage()); }
        jdbc.update("DELETE FROM measure_report_parts WHERE report_id = ?", id);
    }

    @PreDestroy void stop() { worker.shutdownNow(); }

    // ── Reading a line ──────────────────────────────────────────────────────────────────────────────────────────────

    private Job job(UUID id) { return jobs("WHERE id = ?", id).get(0); }

    private List<Job> jobs(String where, Object arg) {
        return jdbc.query("SELECT * FROM measure_reports " + where, (rs, i) -> new Job(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getObject("person_id", UUID.class), rs.getString("measure_key"), rs.getString("title"),
                rs.getObject("from_day", LocalDate.class), rs.getObject("to_day", LocalDate.class), rs.getObject("org_unit_id", UUID.class), rs.getString("part"), rs.getInt("tries")), arg);
    }

    private static Report report(ResultSet rs) throws SQLException {
        return new Report(rs.getObject("id", UUID.class), rs.getString("measure_key"), rs.getString("title"), rs.getObject("from_day", LocalDate.class), rs.getObject("to_day", LocalDate.class), rs.getString("unit_name"), rs.getString("part"), rs.getString("state"),
                rs.getObject("schedule_id") != null, at(rs.getTimestamp("asked_at")), at(rs.getTimestamp("finished_at")), at(rs.getTimestamp("expires_at")), rs.getObject("row_count", Long.class), rs.getObject("size_bytes", Long.class), rs.getString("problem"));
    }

    static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static HandyFlowException missing() { return new HandyFlowException("Report not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
    private static HandyFlowException tooOld() { return new HandyFlowException("This link is too old, or you may not see the report any more. Open My reports in HandyFlow and download again.", HttpStatus.NOT_FOUND, "LINK_EXPIRED"); }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
