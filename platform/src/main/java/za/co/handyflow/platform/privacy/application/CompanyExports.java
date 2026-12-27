package za.co.handyflow.platform.privacy.application;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.shared.EncryptedStringConverter;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantSession;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One button for all data of a company. The work runs in the background, one company at a time; the file can be downloaded for seven days and is then removed.
 * Every owner is told when an export is asked for and when it is ready, because whoever holds it holds the whole company.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyExports {

    /** @param report the list of every table, once it is ready */
    public record Export(UUID id, String state, String askedBy, Instant askedAt, Instant finishedAt, Instant expiresAt, Long size, String sha256, Long records, Long files, String problem, int downloads, String report) {}

    static final int PART = 8 * 1024 * 1024, MOST_TRIES = 3, MOST_A_DAY = 3;
    private static final Duration KEPT = Duration.ofDays(7), LINK_LIVES = Duration.ofMinutes(5);
    private static final Pattern SEALED = Pattern.compile("enc1:[A-Za-z0-9+/=]+"), SEALED_COLUMN = Pattern.compile("_enc$|^encrypted_|_encrypted$|medical_notes|known_threats"), BASE64 = Pattern.compile("[A-Za-z0-9+/]{38,}={0,2}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final TenantTables tables;
    private final FileStorageService store;
    private final FieldEncryptionService encryption;
    private final People people;
    private final PlatformTransactionManager transactions;

    @Autowired(required = false)
    private SchedulerLease lease;
    @Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String webApp;

    /** Its own thread: an export can take many minutes, and the other jobs must not wait for it. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "company-export"); t.setDaemon(true); return t; });
    private final AtomicBoolean working = new AtomicBoolean();

    // ── For the company ─────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional
    public Export ask(UUID tenant, Me me) {
        Integer today = jdbc.queryForObject("SELECT count(*) FROM company_exports WHERE tenant_id = ? AND asked_at > now() - interval '1 day' AND state <> 'FAILED'", Integer.class, tenant);
        if (today != null && today >= MOST_A_DAY) throw People.refuse(HttpStatus.TOO_MANY_REQUESTS, "LIMIT_REACHED", "Three exports in one day is the most. Download one of those, or ask again tomorrow.");
        UUID id = UUID.randomUUID();
        try { jdbc.update("INSERT INTO company_exports (id, tenant_id, asked_by, asked_name) VALUES (?, ?, ?, ?)", id, tenant, me.id(), me.name()); }
        catch (DuplicateKeyException e) { throw People.refuse(HttpStatus.CONFLICT, "EXPORT_RUNNING", "An export is being made already. You get an email when it is ready."); }
        PrivacyLog.write(jdbc, tenant, me.id(), me.name(), "EXPORT_ASKED", "COMPANY_EXPORT", id, "All data of the company", Map.of());
        String who = HtmlUtils.htmlEscape(me.name() == null ? "Somebody" : me.name());
        afterCommit(() -> people.tell(tenant, "An export of all your data was asked for", "<p>" + who + " asked HandyFlow for a copy of all data of your company. If you did not expect this, talk to them and change the passwords of your owners.</p>", "Open Privacy and data", FrontendLinks.to(webApp, "/settings/privacy")));
        return one(tenant, id);
    }

    @Transactional(readOnly = true)
    public List<Export> list(UUID tenant) { return jdbc.query("SELECT * FROM company_exports WHERE tenant_id = ? ORDER BY asked_at DESC LIMIT 20", (rs, i) -> export(rs, false), tenant); }

    @Transactional(readOnly = true)
    public Export one(UUID tenant, UUID id) { return jdbc.query("SELECT * FROM company_exports WHERE tenant_id = ? AND id = ?", (rs, i) -> export(rs, true), tenant, id).stream().findFirst().orElseThrow(() -> People.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Export not found")); }

    /** A link that a browser can download from without the sign-in token, for five minutes. The signed-in person asked for it just now. */
    @Transactional
    public String link(UUID tenant, UUID id, Me me) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        int n = jdbc.update("UPDATE company_exports SET link_hash = ?, link_until = now() + make_interval(secs => ?) WHERE tenant_id = ? AND id = ? AND state = 'READY' AND expires_at > now()", sha256(code), (double) LINK_LIVES.toSeconds(), tenant, id);
        if (n == 0) throw People.refuse(HttpStatus.CONFLICT, "EXPORT_NOT_READY", "This export is not ready, or it has been removed after seven days.");
        PrivacyLog.write(jdbc, tenant, me.id(), me.name(), "EXPORT_DOWNLOADED", "COMPANY_EXPORT", id, "All data of the company", Map.of());
        return "/api/v1/public/company-exports/" + code;
    }

    public record Download(UUID id, String name, long size, List<String> parts) {
        public void to(FileStorageService store, OutputStream out) throws IOException { for (String p : parts) { out.write(store.retrieve(p)); out.flush(); } }
    }

    @Transactional
    public Download open(String code) {
        return TenantSession.system("company-export-link", () -> {
            List<Download> found = code == null || code.length() < 40 ? List.of() : jdbc.query("""
                    UPDATE company_exports e SET downloads = downloads + 1, last_download_at = now() FROM tenants t WHERE t.id = e.tenant_id AND e.link_hash = ? AND e.link_until > now() AND e.state = 'READY' AND e.expires_at > now()
                    RETURNING e.id, t.slug, e.size_bytes, to_char(e.finished_at, 'YYYY-MM-DD')""", (rs, i) -> new Download(rs.getObject(1, UUID.class), "handyflow-" + rs.getString(2) + "-" + rs.getString(4) + ".zip", rs.getLong(3), List.of()), sha256(code));
            if (found.isEmpty()) throw People.refuse(HttpStatus.NOT_FOUND, "LINK_EXPIRED", "This link is too old. Open Privacy and data in HandyFlow and download again.");
            Download d = found.get(0);
            return new Download(d.id(), d.name(), d.size(), jdbc.queryForList("SELECT storage_key FROM company_export_parts WHERE export_id = ? ORDER BY part", String.class, d.id()));
        });
    }

    public FileStorageService store() { return store; }

    // ── The work ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Scheduled(fixedDelay = 30_000, initialDelay = 60_000)
    public void makeNext() {
        if (!working.compareAndSet(false, true)) return;
        worker.submit(() -> {
            try { SchedulerLease.run(lease, "privacy.CompanyExports.makeNext", Duration.ofHours(4), this::makeNextNow); }
            catch (RuntimeException e) { log.error("[Export] {}", e.toString()); }
            finally { working.set(false); }
        });
    }

    void makeNextNow() {
        // Left behind by a server that stopped in the middle.
        jdbc.update("UPDATE company_exports SET state = CASE WHEN tries >= ? THEN 'FAILED' ELSE 'WAITING' END, problem = CASE WHEN tries >= ? THEN 'The server stopped before it was ready' END WHERE state = 'RUNNING' AND started_at < now() - interval '4 hours'", MOST_TRIES, MOST_TRIES);
        List<Map<String, Object>> next = jdbc.queryForList("""
                UPDATE company_exports SET state = 'RUNNING', started_at = now(), tries = tries + 1 WHERE id = (SELECT id FROM company_exports WHERE state = 'WAITING' ORDER BY asked_at LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id, tenant_id, tries""");
        if (next.isEmpty()) return;
        UUID id = (UUID) next.get(0).get("id"), tenant = (UUID) next.get(0).get("tenant_id");
        try { TenantSession.company(tenant, () -> make(id, tenant)); }
        catch (RuntimeException e) {
            boolean last = ((Number) next.get(0).get("tries")).intValue() >= MOST_TRIES;
            log.error("[Export] {} failed{}: {}", id, last ? " for the last time" : "", e.toString(), e);
            jdbc.update("UPDATE company_exports SET state = ?, problem = ? WHERE id = ?", last ? "FAILED" : "WAITING", last ? "It could not be made. HandyFlow has been told." : null, id);
            dropParts(id);
        }
    }

    private void make(UUID id, UUID tenant) {
        Path zip = null;
        try {
            zip = Files.createTempFile("hf-export", ".zip");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            ExportWriter.Report report;
            // One moment for every table: what is saved meanwhile is not half in it.
            TransactionTemplate one = new TransactionTemplate(transactions);
            one.setReadOnly(true);
            one.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            Path file = zip;
            try (OutputStream out = new DigestOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(file)), digest)) {
                report = one.execute(t -> {
                    try { return new ExportWriter(jdbc, store::retrieve, this::plain).write(tenant, people.company(tenant), tables.all(), out); }
                    catch (IOException e) { throw new IllegalStateException(e); }
                });
            }
            dropParts(id);
            int part = 0;
            try (InputStream in = Files.newInputStream(file)) {
                for (byte[] b = in.readNBytes(PART); b.length > 0; b = in.readNBytes(PART)) {
                    String key = store.store("company-exports/" + tenant + "/" + id, "part-" + part + ".bin", "application/octet-stream", b);
                    jdbc.update("INSERT INTO company_export_parts (export_id, tenant_id, part, storage_key) VALUES (?, ?, ?, ?)", id, tenant, part++, key);
                }
            }
            jdbc.update("UPDATE company_exports SET state = 'READY', finished_at = now(), expires_at = now() + make_interval(days => ?), size_bytes = ?, sha256 = ?, records = ?, files = ?, report = CAST(? AS jsonb), problem = NULL WHERE id = ?",
                    (int) KEPT.toDays(), Files.size(file), HexFormat.of().formatHex(digest.digest()), report.records(), report.files(), PrivacyLog.json(report), id);
            people.tell(tenant, "Your export is ready", "<p>All data of your company is ready: " + report.records() + " records and " + report.files() + " files. You can download it for seven days. A list in the file says what is not in it, and why.</p>", "Download it", FrontendLinks.to(webApp, "/settings/privacy"));
        } catch (IOException | NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        finally { if (zip != null) try { Files.deleteIfExists(zip); } catch (IOException e) { log.warn("[Export] a temporary file stays behind: {}", zip); } }
    }

    /** The value as the person typed it. Null when it was encrypted and cannot be opened. */
    String plain(String column, String stored) {
        try {
            if (stored.contains("enc1:")) {
                Matcher m = SEALED.matcher(stored);
                StringBuilder out = new StringBuilder();
                while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(EncryptedStringConverter.decode(m.group())));
                return m.appendTail(out).toString();
            }
            return SEALED_COLUMN.matcher(column).find() && BASE64.matcher(stored).matches() ? encryption.decrypt(stored) : stored;
        } catch (RuntimeException e) { return null; }
    }

    /** Each night: the files of exports older than seven days. */
    @Scheduled(cron = "0 40 2 * * *", zone = "Africa/Johannesburg")
    public void removeOld() { SchedulerLease.run(lease, "privacy.CompanyExports.removeOld", Duration.ofMinutes(30), this::removeOldNow); }

    void removeOldNow() {
        for (UUID id : jdbc.queryForList("SELECT id FROM company_exports WHERE state = 'READY' AND expires_at <= now()", UUID.class)) {
            dropParts(id);
            jdbc.update("UPDATE company_exports SET state = 'EXPIRED', link_hash = NULL WHERE id = ?", id);
        }
    }

    private void dropParts(UUID id) {
        for (String key : jdbc.queryForList("SELECT storage_key FROM company_export_parts WHERE export_id = ?", String.class, id)) {
            try { store.delete(key); } catch (IOException e) { log.warn("[Export] a part could not be removed: {}", e.getMessage()); }
        }
        jdbc.update("DELETE FROM company_export_parts WHERE export_id = ?", id);
    }

    @PreDestroy void stop() { worker.shutdownNow(); }

    private static Export export(ResultSet rs, boolean withReport) throws SQLException {
        return new Export(rs.getObject("id", UUID.class), rs.getString("state"), rs.getString("asked_name"), at(rs.getTimestamp("asked_at")), at(rs.getTimestamp("finished_at")), at(rs.getTimestamp("expires_at")), rs.getObject("size_bytes", Long.class),
                rs.getString("sha256"), rs.getObject("records", Long.class), rs.getObject("files", Long.class), rs.getString("problem"), rs.getInt("downloads"), withReport ? rs.getString("report") : null);
    }

    static Instant at(Timestamp t) { return t == null ? null : t.toInstant(); }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static void afterCommit(Runnable work) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) { work.run(); return; }
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() { @Override public void afterCommit() { work.run(); } });
    }
}
