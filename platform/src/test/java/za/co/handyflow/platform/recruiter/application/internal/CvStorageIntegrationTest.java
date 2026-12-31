package za.co.handyflow.platform.recruiter.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.documents.application.DocumentScanner;
import za.co.handyflow.platform.documents.application.DocumentStore;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.recruiter.dto.SubmitApplicationRequest;
import za.co.handyflow.platform.recruiter.dto.UpdateApplicantRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A CV from the form to its removal, and the move of the old folder. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class CvStorageIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    private static final byte[] FIRST = pdf("first"), SECOND = pdf("second");

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired DocumentStore store;
    @Autowired RecruiterService recruiter;
    @Autowired RecruiterRetentionService retention;
    @Autowired SchedulerLease lease;
    @MockitoBean EmailService email;

    private TenantId t;
    private UUID job;
    private Path folder;
    private LocalCvStorage disk;

    @BeforeEach void company() throws IOException {
        jdbc.update("UPDATE rec_applicants SET cv_url = NULL");
        t = newCompany();
        job = UUID.randomUUID();
        jdbc.update("INSERT INTO rec_jobs (id, tenant_id, title, slug, description, status) VALUES (?, ?, 'Baker', ?, 'Bakes bread', 'OPEN')", job, t.getValue(), "baker-" + job);
        folder = Files.createTempDirectory("cvs");
        disk = new LocalCvStorage(folder.toString());
    }

    // ── the life of a CV ──────────────────────────────────────────────────────

    @Test @DisplayName("Upload and read: it is in the shared store, nothing is on disk, and a server with an empty disk opens it")
    void uploadAndRead() {
        UUID application = apply("thandi@example.com", FIRST);
        assertArrayEquals(FIRST, recruiter.getCvBytes(t, application));
        String reference = cv("thandi@example.com");
        assertTrue(reference.startsWith("store://"), reference);
        assertEquals("RECRUITER " + FIRST.length, jdbc.queryForObject("SELECT owner_module || ' ' || size_bytes FROM document_store_objects WHERE storage_key = ?", String.class, reference.substring(8)));
        assertFalse(reference.contains("Thandi"), "no name of a person in the key");
        assertArrayEquals(FIRST, server(scanner(DocumentScanner.Status.SKIPPED), false).retrieve(t, reference), "the other server");
    }

    @Test @DisplayName("Replace: the newer CV is read, and the file of the older one is gone")
    void replace() {
        UUID application = apply("thandi@example.com", FIRST);
        String old = cv("thandi@example.com");
        recruiter.updateApplicantProfile(jdbc.queryForObject("SELECT portal_token FROM rec_applicants WHERE tenant_id = ?", String.class, t.getValue()),
                new UpdateApplicantRequest(null, null, null, null, base64(SECOND), "new.pdf"));
        assertArrayEquals(SECOND, recruiter.getCvBytes(t, application));
        assertGone(old);
    }

    @Test @DisplayName("Remove: the details of the applicant and the file go together")
    void remove() {
        apply("thandi@example.com", FIRST);
        String reference = cv("thandi@example.com");
        UUID applicant = applicant("thandi@example.com");
        jdbc.update("UPDATE rec_applications SET stage = 'REJECTED', updated_at = now()::timestamp - interval '5 years', stage_changed_at = now()::timestamp - interval '5 years' WHERE applicant_id = ?", applicant);
        jdbc.update("UPDATE rec_applicants SET updated_at = now()::timestamp - interval '5 years' WHERE id = ?", applicant);
        assertEquals(1, retention.remove(t, List.of(applicant), UUID.randomUUID()).removed());
        assertGone(reference);
        assertNull(jdbc.queryForObject("SELECT cv_url FROM rec_applicants WHERE id = ?", String.class, applicant));
    }

    @Test @DisplayName("Another company gets nothing, by the application or by the reference")
    void otherCompany() {
        UUID application = apply("thandi@example.com", FIRST);
        TenantId other = newCompany();
        assertThrows(ResourceNotFoundException.class, () -> recruiter.getCvBytes(other, application));
        StoredCvStorage cvs = server(scanner(DocumentScanner.Status.SKIPPED), false);
        String reference = cv("thandi@example.com");
        assertThrows(HandyFlowException.class, () -> cvs.retrieve(other, reference));
        cvs.delete(other, reference, "not theirs");
        assertArrayEquals(FIRST, recruiter.getCvBytes(t, application), "and cannot delete it");
    }

    @Test @DisplayName("The malware scan: infected is refused, and so is unscanned when a scan is required")
    void scan() {
        assertEquals("CV_INFECTED", assertThrows(HandyFlowException.class, () -> server(scanner(DocumentScanner.Status.INFECTED), false).store(t, FIRST)).getErrorCode());
        assertEquals("CV_NOT_SCANNED", assertThrows(HandyFlowException.class, () -> server(scanner(DocumentScanner.Status.ERROR), true).store(t, FIRST)).getErrorCode());
        assertEquals("CV_NOT_SCANNED", assertThrows(HandyFlowException.class, () -> server(scanner(DocumentScanner.Status.SKIPPED), true).store(t, FIRST)).getErrorCode());
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM document_store_objects WHERE tenant_id = ?", Integer.class, t.getValue()));
        assertTrue(server(scanner(DocumentScanner.Status.CLEAN), true).store(t, FIRST).startsWith("store://"));
    }

    // ── the move ──────────────────────────────────────────────────────────────

    @Test @DisplayName("Check counts and changes nothing; move copies, compares and deletes; a second move finds nothing to do")
    void moveTwice() throws IOException {
        String a = onDisk("a@example.com", FIRST), b = onDisk("b@example.com", SECOND);
        disk.write(pdf("belongs to nobody"));
        RecruiterCvMove move = mover(server(scanner(DocumentScanner.Status.SKIPPED), false));

        assertEquals(new RecruiterCvMove.Summary(2, 0, FIRST.length + SECOND.length, 0, 0, 1), move.run(false));
        assertEquals(List.of(a, b), List.of(cv("a@example.com"), cv("b@example.com")));

        assertEquals(new RecruiterCvMove.Summary(2, 2, FIRST.length + SECOND.length, 0, 0, 1), move.run(true));
        StoredCvStorage elsewhere = server(scanner(DocumentScanner.Status.SKIPPED), false);
        assertArrayEquals(FIRST, elsewhere.retrieve(t, cv("a@example.com")));
        assertArrayEquals(SECOND, elsewhere.retrieve(t, cv("b@example.com")));
        assertNull(disk.read(a));
        assertNull(disk.read(b));
        assertEquals(1, disk.all().size(), "a file without an applicant is counted, not deleted");
        assertEquals("MOVED " + FIRST.length + " " + RecruiterCvMove.sha256(FIRST) + " true", moved(a));

        assertEquals(new RecruiterCvMove.Summary(0, 0, 0, 0, 0, 1), move.run(true));
        assertEquals(2, jdbc.queryForObject("SELECT count(*)::int FROM document_store_objects WHERE tenant_id = ? AND deleted_at IS NULL", Integer.class, t.getValue()));
    }

    @Test @DisplayName("A missing file is listed with the applicant, the others are moved, and it is moved when it turns up")
    void missing() throws IOException {
        String gone = onDisk("gone@example.com", FIRST), empty = onDisk("empty@example.com", new byte[0]);
        onDisk("here@example.com", SECOND);
        disk.delete(gone);
        RecruiterCvMove move = mover(server(scanner(DocumentScanner.Status.SKIPPED), false));

        assertEquals(new RecruiterCvMove.Summary(3, 1, SECOND.length, 1, 1, 0), move.run(true));
        assertEquals("empty@example.com LEFT, gone@example.com MISSING", listed());
        assertEquals(empty, cv("empty@example.com"));

        Files.write(folder.resolve(gone.substring(8)), FIRST);   // as on the server that does have it
        assertEquals(1, move.run(true).moved());
        assertEquals("empty@example.com LEFT", listed());
    }

    @Test @DisplayName("A copy that is not the same as the original is thrown away, and the old file stays")
    void damagedCopy() throws IOException {
        String old = onDisk("a@example.com", FIRST);
        StoredCvStorage forgetful = new StoredCvStorage(store, scanner(DocumentScanner.Status.SKIPPED), disk, "store", false, "database") {
            @Override public byte[] retrieve(TenantId tenant, String reference) { return SECOND; }
        };
        assertEquals(new RecruiterCvMove.Summary(1, 0, 0, 0, 1, 0), mover(forgetful).run(true));
        assertEquals(old, cv("a@example.com"));
        assertArrayEquals(FIRST, disk.read(old));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM document_store_objects WHERE tenant_id = ? AND deleted_at IS NULL", Integer.class, t.getValue()));
    }

    @Test @DisplayName("A move that was interrupted is finished: half a copy is dropped, and an old file that was left is deleted")
    void interrupted() throws IOException {
        StoredCvStorage cvs = server(scanner(DocumentScanner.Status.SKIPPED), false);
        String old = onDisk("a@example.com", FIRST), half = cvs.store(t, FIRST);
        jdbc.update("INSERT INTO rec_cv_moves (id, tenant_id, applicant_id, old_reference, new_reference, status) VALUES (gen_random_uuid(), ?, ?, ?, ?, 'COPIED')", t.getValue(), applicant("a@example.com"), old, half);
        assertEquals(1, mover(cvs).run(true).moved());
        assertGone(half);

        Files.write(folder.resolve(old.substring(8)), FIRST);
        jdbc.update("UPDATE rec_cv_moves SET old_deleted_at = NULL");
        mover(cvs).run(true);
        assertNull(disk.read(old));
    }

    @Test @DisplayName("A PDF inside the applicant's record is moved the same way")
    void inTheRecord() throws IOException {
        onDisk("a@example.com", FIRST);
        jdbc.update("UPDATE rec_applicants SET cv_url = ? WHERE tenant_id = ?", base64(SECOND), t.getValue());
        StoredCvStorage cvs = server(scanner(DocumentScanner.Status.SKIPPED), false);
        assertEquals(1, new RecruiterCvMigrationService(jdbc, mover(cvs)).migrate(t, null, null).moved());
        assertArrayEquals(SECOND, cvs.retrieve(t, cv("a@example.com")));
        assertEquals("MOVED", jdbc.queryForObject("SELECT status FROM rec_cv_moves WHERE tenant_id = ? AND old_reference = 'record'", String.class, t.getValue()));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static byte[] pdf(String text) { return ("%PDF-1.4 " + text).getBytes(StandardCharsets.UTF_8); }

    private static String base64(byte[] b) { return Base64.getEncoder().encodeToString(b); }

    private static DocumentScanner scanner(DocumentScanner.Status status) { return (name, type, content) -> new DocumentScanner.Result(status, null); }

    private StoredCvStorage server(DocumentScanner scanner, boolean scanRequired) { return new StoredCvStorage(store, scanner, disk, "store", scanRequired, "database"); }

    private RecruiterCvMove mover(StoredCvStorage cvs) { return new RecruiterCvMove(jdbc, tx, cvs, disk, lease, "off"); }

    private TenantId newCompany() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Bakery', ?, ?, 'ACTIVE')", id, id, "c-" + id, id + "@example.com");
        return TenantId.of(id);
    }

    private UUID apply(String address, byte[] cv) {
        recruiter.submitApplication(t, job, new SubmitApplicationRequest("Thandi", "Nkosi", address, null, null, null, null, base64(cv), "Thandi Nkosi.pdf", "CAREERS_PAGE", null, true, null, null));
        return jdbc.queryForObject("SELECT id FROM rec_applications WHERE applicant_id = ?", UUID.class, applicant(address));
    }

    /** An applicant from before V1544. */
    private String onDisk(String address, byte[] cv) throws IOException {
        String reference = disk.write(cv);
        jdbc.update("INSERT INTO rec_applicants (tenant_id, first_name, last_name, email, cv_url, portal_token) VALUES (?, 'Old', 'Applicant', ?, ?, ?)", t.getValue(), address, reference, UUID.randomUUID().toString());
        return reference;
    }

    private UUID applicant(String address) { return jdbc.queryForObject("SELECT id FROM rec_applicants WHERE tenant_id = ? AND email = ?", UUID.class, t.getValue(), address); }

    private String cv(String address) { return jdbc.queryForObject("SELECT cv_url FROM rec_applicants WHERE tenant_id = ? AND email = ?", String.class, t.getValue(), address); }

    private String moved(String old) { return jdbc.queryForObject("SELECT status || ' ' || size_bytes || ' ' || sha256 || ' ' || (old_deleted_at IS NOT NULL)::text FROM rec_cv_moves WHERE old_reference = ?", String.class, old); }

    /** The query of docs/recruiter/CV_STORAGE.md, in short. */
    private String listed() {
        return jdbc.queryForObject("SELECT string_agg(a.email || ' ' || m.status, ', ' ORDER BY a.email) FROM rec_cv_moves m JOIN rec_applicants a ON a.id = m.applicant_id AND a.cv_url = m.old_reference WHERE m.tenant_id = ?", String.class, t.getValue());
    }

    private void assertGone(String reference) {
        assertThrows(IOException.class, () -> store.get(t, reference.substring(8)));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM stored_files WHERE storage_key = ?", Integer.class, reference.substring(8)));
    }
}
