package za.co.handyflow.platform.recruiter.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.recruiter.domain.model.RecruiterSecurityRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Moves the CVs in the folder of this server into the shared store: docs/recruiter/CV_STORAGE.md. It runs at the start of a server when
 * recruiter.cv-storage.move-old is "check" (count only) or "move". Each server has its own folder, so each must do it; the lease makes them
 * take turns. Repeating it does no harm.
 * <p>
 * One CV at a time: copy and commit, read the copy back and compare size and hash, point the applicant to it, and only then delete the old
 * file. What happened to each is in rec_cv_moves. A file that is not here is written down there as MISSING, never passed over.
 */
@Slf4j
@Component
public class RecruiterCvMove {

    static final String LEASE = "recruiter-cv-move";
    /** old_reference of a CV that was inside the applicant's record. */
    static final String IN_RECORD = "record";

    public record Summary(int applicants, int moved, long bytes, int missing, int left, int filesWithoutApplicant) {}

    enum Outcome { MOVED, MISSING, LEFT, GONE }

    private record Row(UUID id, UUID tenant, String cv) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final StoredCvStorage cvs;
    private final LocalCvStorage disk;
    private final SchedulerLease lease;
    private final String mode;

    public RecruiterCvMove(JdbcTemplate jdbc, TransactionTemplate tx, StoredCvStorage cvs, LocalCvStorage disk, SchedulerLease lease,
                           @Value("${recruiter.cv-storage.move-old:off}") String mode) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.cvs = cvs;
        this.disk = disk;
        this.lease = lease;
        this.mode = mode == null || mode.isBlank() ? "off" : mode.trim();
        if (!Set.of("off", "check", "move").contains(this.mode)) throw new IllegalStateException("recruiter.cv-storage.move-old must be off, check or move, not " + mode);
        if (this.mode.equals("move") && !cvs.toStore()) throw new IllegalStateException("recruiter.cv-storage.move-old=move needs recruiter.cv-storage.provider=store");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        if (!mode.equals("off")) Thread.ofVirtual().name("cv-move").start(this::whenItIsOurTurn);
    }

    private void whenItIsOurTurn() {
        try {
            for (int i = 0; i < 240; i++) {
                if (lease.runExclusively(LEASE, Duration.ofHours(6), () -> run(mode.equals("move")))) return;
                Thread.sleep(Duration.ofSeconds(30));
            }
            log.error("[CV move] Did not start: another server was busy with it for two hours. Restart this server to try again");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("[CV move] Stopped. Nothing is lost; it goes on from here at the next start", e);
        }
    }

    Summary run(boolean move) {
        int applicants = 0, moved = 0, missing = 0, left = 0;
        long bytes = 0;
        if (move) finishDeleting();
        UUID after = new UUID(0, 0);
        List<Row> rows;
        while (!(rows = jdbc.query("SELECT id, tenant_id, cv_url FROM rec_applicants WHERE cv_url LIKE 'local://%' AND id > ? ORDER BY id LIMIT 200",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)), after)).isEmpty()) {
            for (Row r : rows) {
                after = r.id;
                applicants++;
                byte[] file;
                try { file = disk.read(r.cv); }
                catch (IOException e) { note(r, "LEFT", "The old file could not be read: " + e.getMessage()); left++; continue; }
                if (file == null) { missing += note(r, "MISSING", "Not in " + disk.folder() + " on " + server()); continue; }
                String problem = RecruiterSecurityRules.cvProblem(file, null);
                if (problem != null) { note(r, "LEFT", problem); left++; continue; }
                if (!move) { bytes += file.length; continue; }
                switch (move(TenantId.of(r.tenant), r.id, r.cv, r.cv, file)) {
                    case MOVED -> { moved++; bytes += file.length; deleteOld(r.id, r.cv); }
                    case LEFT -> left++;
                    default -> { }   // the applicant sent a newer CV in the meantime
                }
            }
        }
        Summary s = new Summary(applicants, moved, bytes, missing, left, withoutApplicant());
        log.info("[CV move] {} on {} ({}): {}", move ? "Done" : "Check only", server(), disk.folder(), s);
        if (missing + left > 0) log.error("[CV move] {} CV(s) are missing here and {} were left. The list of applicants: docs/recruiter/CV_STORAGE.md", missing, left);
        if (s.filesWithoutApplicant > 0) log.warn("[CV move] {} file(s) in the folder belong to no applicant (replaced or removed earlier). They were not touched", s.filesWithoutApplicant);
        return s;
    }

    /**
     * Copies one CV and points the applicant to the copy.
     *
     * @param label what rec_cv_moves calls the old place
     * @param old   what cv_url holds now; if it has changed when the copy is ready, the copy is dropped
     */
    Outcome move(TenantId tenant, UUID applicant, String label, String old, byte[] bytes) {
        String sha = sha256(bytes);
        for (String half : jdbc.queryForList("SELECT new_reference FROM rec_cv_moves WHERE applicant_id = ? AND old_reference = ? AND status = 'COPIED'", String.class, applicant, label))
            cvs.delete(tenant, half, "An interrupted move of a CV");
        String copy;
        try {
            copy = tx.execute(s -> {
                String made = cvs.store(tenant, bytes);
                write(tenant.getValue(), applicant, label, made, bytes.length, sha, "COPIED", null);
                return made;
            });
        } catch (HandyFlowException e) {
            write(tenant.getValue(), applicant, label, null, bytes.length, sha, "LEFT", e.getMessage());
            return Outcome.LEFT;
        }
        // The copy is committed, so this reads what is really stored.
        if (!sameBytes(tenant, copy, bytes.length, sha)) {
            cvs.delete(tenant, copy, "The copy of a CV was not the same as the original");
            write(tenant.getValue(), applicant, label, null, bytes.length, sha, "LEFT", "The copy was not the same as the original");
            return Outcome.LEFT;
        }
        boolean switched = Boolean.TRUE.equals(tx.execute(s -> {
            if (jdbc.update("UPDATE rec_applicants SET cv_url = ? WHERE id = ? AND tenant_id = ? AND cv_url = ?", copy, applicant, tenant.getValue(), old) == 1) {
                write(tenant.getValue(), applicant, label, copy, bytes.length, sha, "MOVED", null);
                return true;
            }
            cvs.delete(tenant, copy, "The applicant changed while the CV was moved");
            jdbc.update("DELETE FROM rec_cv_moves WHERE applicant_id = ? AND old_reference = ?", applicant, label);
            return false;
        }));
        return switched ? Outcome.MOVED : Outcome.GONE;
    }

    private boolean sameBytes(TenantId tenant, String reference, long size, String sha) {
        try {
            byte[] back = cvs.retrieve(tenant, reference);
            return back.length == size && sha256(back).equals(sha);
        } catch (HandyFlowException e) { return false; }
    }

    private void deleteOld(UUID applicant, String old) {
        try {
            disk.delete(old);
            jdbc.update("UPDATE rec_cv_moves SET old_deleted_at = now() WHERE applicant_id = ? AND old_reference = ?", applicant, old);
        } catch (IOException e) { log.error("[CV move] The CV of applicant {} was moved, but the old file could not be deleted: {}", applicant, e.getMessage()); }
    }

    /** Old files whose copy is in use, left behind when the server stopped between the two steps. The copy is read once more first. */
    private void finishDeleting() {
        record Half(UUID applicant, UUID tenant, String old, String now, long size, String sha) {}
        for (Half h : jdbc.query("SELECT m.applicant_id, m.tenant_id, m.old_reference, m.new_reference, m.size_bytes, m.sha256 FROM rec_cv_moves m JOIN rec_applicants a ON a.id = m.applicant_id AND a.cv_url = m.new_reference "
                        + "WHERE m.status = 'MOVED' AND m.old_deleted_at IS NULL AND m.old_reference LIKE 'local://%'",
                (rs, i) -> new Half(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6))))
            if (sameBytes(TenantId.of(h.tenant), h.now, h.size, h.sha)) deleteOld(h.applicant, h.old);
    }

    private int withoutApplicant() {
        try {
            Set<String> used = new HashSet<>(jdbc.queryForList("SELECT cv_url FROM rec_applicants WHERE cv_url LIKE 'local://%'", String.class));
            return (int) disk.all().stream().filter(f -> !used.contains(f)).count();
        } catch (IOException e) { log.warn("[CV move] The folder could not be listed: {}", e.getMessage()); return 0; }
    }

    /** One line about a CV that stays where it is, unless the applicant has sent another since. Returns how many lines were written. */
    private int note(Row r, String status, String detail) {
        if (jdbc.queryForList("SELECT 1 FROM rec_applicants WHERE id = ? AND cv_url = ?", Integer.class, r.id, r.cv).isEmpty()) return 0;
        write(r.tenant, r.id, r.cv, null, null, null, status, detail);
        log.error("[CV move] {}: applicant {} of company {}: {}", status, r.id, r.tenant, detail);
        return 1;
    }

    private void write(UUID tenant, UUID applicant, String old, String now, Integer size, String sha, String status, String detail) {
        jdbc.update("INSERT INTO rec_cv_moves (id, tenant_id, applicant_id, old_reference, new_reference, size_bytes, sha256, status, detail) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (applicant_id, old_reference) DO UPDATE SET new_reference = EXCLUDED.new_reference, size_bytes = EXCLUDED.size_bytes, sha256 = EXCLUDED.sha256, "
                        + "status = EXCLUDED.status, detail = EXCLUDED.detail, updated_at = now()",
                UUID.randomUUID(), tenant, applicant, old, now, size, sha, status, detail == null || detail.length() <= 500 ? detail : detail.substring(0, 500));
    }

    static String sha256(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String server() {
        try { return InetAddress.getLocalHost().getHostName(); } catch (IOException e) { return "this server"; }
    }
}
