package za.co.handyflow.platform.workers.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.TwoCompanies;
import za.co.handyflow.platform.identity.access.Memberships;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.SyncHandler;
import za.co.handyflow.platform.shared.WorkerApp;
import za.co.handyflow.platform.shared.WorkerToken;
import za.co.handyflow.platform.workers.application.Sync.Item;
import za.co.handyflow.platform.workers.application.Sync.Result;
import za.co.handyflow.platform.workers.application.Sync.State;
import za.co.handyflow.platform.workers.application.WorkerSignIn.Proof;
import za.co.handyflow.platform.workers.application.WorkerSignIn.Registered;
import za.co.handyflow.platform.workers.application.WorkerSignIn.Session;
import za.co.handyflow.platform.workers.application.Workers.Add;
import za.co.handyflow.platform.workers.application.Workers.Handover;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Field workers from the code of the supervisor to the invoice, with an app that is made for the test. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class WorkersIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    /** An app whose module does as it is told: {"say": "MOVED_ON" | "WRONG" | "BROKEN"}. */
    static class Recorder implements WorkerApp, SyncHandler {
        static final List<Item> DONE = java.util.Collections.synchronizedList(new ArrayList<>());
        static boolean movedOn = true;
        @Override public String key() { return "test-app"; }
        @Override public String app() { return key(); }
        @Override public String name() { return "Test app"; }
        @Override public String moduleKey() { return "fuel"; }
        @Override public Set<String> permissions() { return Set.of("FUEL_DRIVER"); }
        @Override public List<Route> routes() { return List.of(); }
        @Override public Set<String> types() { return Set.of("JOB_DONE"); }
        @Override public Set<String> fileTypes() { return Set.of("JOB_PHOTO"); }
        @Override public void apply(Item i) {
            switch (i.payload().path("say").asText()) {
                case "MOVED_ON" -> { if (movedOn) throw new IllegalStateException("The job was given to somebody else."); }
                case "WRONG" -> throw new IllegalArgumentException("The litres are missing.");
                case "SLOW" -> { try { Thread.sleep(300); } catch (InterruptedException e) { throw new IllegalStateException(e); } }
                case "BROKEN" -> throw new ArithmeticException("fault");
                default -> { }
            }
            DONE.add(i);
        }
    }

    @TestConfiguration static class Config { @Bean Recorder recorder() { return new Recorder(); } }

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired Workers workers;
    @Autowired WorkerSignIn signIn;
    @Autowired Sync sync;
    @Autowired Memberships memberships;
    @Autowired ObjectMapper json;

    AuthResponse zeta;
    TenantId z;
    UUID owner;

    /** A phone: it has a key, and its clock never shows the same time twice. */
    static final class Phone {
        final KeyPair keys; UUID id; long at = System.currentTimeMillis() - 60_000;
        Phone() { try { keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair(); } catch (Exception e) { throw new IllegalStateException(e); } }
        String key() { byte[] x = keys.getPublic().getEncoded(); return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOfRange(x, x.length - 32, x.length)); }
        Proof prove(String purpose, String... parts) { return proveAt(++at, purpose, parts); }
        Proof proveAt(long when, String purpose, String... parts) {
            try {
                Signature s = Signature.getInstance("Ed25519"); s.initSign(keys.getPrivate()); s.update(WorkerRules.signed(purpose, id.toString(), when, parts).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                return new Proof(id, when, Base64.getUrlEncoder().withoutPadding().encodeToString(s.sign()));
            } catch (Exception e) { throw new IllegalStateException(e); }
        }
    }

    @BeforeEach void aCompany() {
        zeta = TwoCompanies.company(registration, legal);
        z = TenantId.of(zeta.tenantId()); owner = zeta.userId();
        Recorder.DONE.clear(); Recorder.movedOn = true;
        TwoCompanies.as(jdbc, zeta.tenantId(), owner);
    }

    @AfterEach void leave() { TwoCompanies.nobody(); }

    private UUID employee(UUID tenant, String number, String phone) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO hr_employees (id, tenant_id, employee_number, first_name, last_name, phone, start_date, gross_salary) VALUES (?, ?, ?, 'Sipho', 'Dlamini', ?, DATE '2024-01-01', 10000)", id, tenant, number, phone);
        return id;
    }
    private Handover worker(String number) { return workers.add(z, owner, new Add(employee(zeta.tenantId(), number, null), "test-app", null, null, null, null)); }
    private Phone phone(String code) { Phone p = new Phone(); p.id = signIn.register(code, p.key(), "Test phone").deviceId(); return p; }
    private Session in(Phone p, String who, String pin) { return signIn.signIn(p.prove("SIGN_IN", who, pin), who, pin); }
    private Session renew(Phone p, String token) { return signIn.renew(p.prove("RENEW", token), token); }
    private WorkerToken token(Phone p, Session s) {
        UUID id = jdbc.queryForObject("SELECT id FROM worker_sessions WHERE token_hash = ?", UUID.class, WorkerRules.sha256(s.refreshToken()));
        return new WorkerToken("test-app", p.id, id, s.sendOnly());
    }
    /** Signed in with a PIN of their own. */
    private Session ready(Phone p, Handover h, String pin) {
        Session first = in(p, h.staffNo(), h.pin());
        signIn.changePin(h.workerId(), token(p, first), h.pin(), pin);
        return renew(p, first.refreshToken());
    }
    private Item item(String type, String content, Instant at) { try { return new Item(UUID.randomUUID(), type, json.readTree(content), at, "+02:00"); } catch (Exception e) { throw new IllegalStateException(e); } }
    private Item job(String say, Instant at) { return item("JOB_DONE", "{\"say\":\"" + say + "\"}", at); }
    private static Instant ago(Duration d) { return Instant.now().minus(d); }
    private static HandyFlowException refused(String code, org.junit.jupiter.api.function.Executable what) { HandyFlowException e = assertThrows(HandyFlowException.class, what); assertEquals(code, e.getErrorCode()); return e; }
    private int daysOf(UUID worker) { return jdbc.queryForObject("SELECT count(*)::int FROM worker_activity_days WHERE membership_id = ?", Integer.class, worker); }

    @Test @DisplayName("From the supervisor to the first day: a membership without the web, a code that works once, a PIN of one's own")
    void start() {
        UUID e = employee(zeta.tenantId(), "D-7", "082 123 4567");
        Handover h = workers.add(z, owner, new Add(e, "test-app", null, null, null, null));
        assertEquals("WORKER", jdbc.queryForObject("SELECT member_type FROM users WHERE id = ?", String.class, h.workerId()));
        assertEquals(h.workerId(), jdbc.queryForObject("SELECT user_id FROM hr_employees WHERE id = ?", UUID.class, e));
        assertTrue(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, h.workerId()).endsWith(".invalid"));
        refused("ALREADY_EXISTS", () -> workers.add(z, owner, new Add(e, "test-app", null, null, null, null)));

        Phone p = new Phone();
        Registered r = signIn.register(h.code().code().toLowerCase().replace("-", " "), p.key(), "Test phone");
        p.id = r.deviceId();
        assertFalse(r.shared()); assertEquals("D-7", r.staffNo()); assertEquals(72, r.offlineHours());
        refused("CODE_WRONG", () -> signIn.register(h.code().code(), new Phone().key(), "x"));

        Session first = in(p, "+27 82 123 4567", h.pin());   // the phone number is as good as the staff number
        assertTrue(first.mustChangePin()); assertEquals(Set.of(), first.permissions());
        refused("PIN_WEAK", () -> signIn.changePin(h.workerId(), token(p, first), h.pin(), "123456"));
        signIn.changePin(h.workerId(), token(p, first), h.pin(), "804716");
        assertEquals(Set.of("FUEL_DRIVER"), renew(p, first.refreshToken()).permissions());
        assertEquals(1, daysOf(h.workerId()));
        assertEquals(1, workers.list(z).size());
    }

    @Test @DisplayName("Lost phone: blocked at once, told to empty itself, and the PIN is worth nothing on another phone")
    void lostPhone() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        Session s = ready(p, h, "804716");
        WorkerToken t = token(p, s);
        assertTrue(signIn.open(t));
        workers.revoke(z, owner, p.id, "Left in a taxi");
        assertFalse(signIn.open(t));
        refused("DEVICE_REVOKED", () -> renew(p, s.refreshToken()));
        refused("DEVICE_REVOKED", () -> in(p, "D-1", "804716"));
        // Somebody who has the number and the PIN but not the key of a phone; and somebody who only knows the ID of the lost one, who hears nothing about it.
        Phone thief = new Phone(); thief.id = p.id;
        refused("DEVICE_UNKNOWN", () -> in(thief, "D-1", "804716"));
        Phone next = phone(workers.codeFor(z, owner, h.workerId(), "test-app").code());
        assertEquals(h.workerId(), in(next, "D-1", "804716").userId());
        AuthResponse omega = TwoCompanies.company(registration, legal);
        refused("NOT_FOUND", () -> workers.revoke(TenantId.of(omega.tenantId()), owner, next.id, "x"));
    }

    @Test @DisplayName("Five wrong PINs lock it for 15 minutes, also for the right one; the supervisor can give a new one")
    void wrongPin() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        for (int i = 0; i < 4; i++) refused("PIN_WRONG", () -> in(p, "D-1", "000001"));
        refused("PIN_WRONG", () -> in(p, "nobody", "000001"));   // counts for nobody
        refused("PIN_LOCKED", () -> in(p, "D-1", "000001"));
        refused("PIN_LOCKED", () -> in(p, "D-1", h.pin()));
        assertNotNull(workers.list(z).get(0).pinLockedUntil());
        jdbc.update("UPDATE workers SET pin_locked_until = now() - interval '1 second' WHERE membership_id = ?", h.workerId());
        assertNotNull(in(p, "D-1", h.pin()));
        for (int i = 0; i < 4; i++) refused("PIN_WRONG", () -> in(p, "D-1", "000001"));
        refused("PIN_LOCKED", () -> in(p, "D-1", "000001"));
        String pin = workers.resetPin(z, owner, h.workerId());
        assertTrue(in(p, "D-1", pin).mustChangePin());
    }

    @Test @DisplayName("A request that was seen before, or signed by a clock that is far off, does not work")
    void proofs() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        Proof once = p.prove("SIGN_IN", "D-1", h.pin());
        signIn.signIn(once, "D-1", h.pin());
        refused("DEVICE_REPEATED", () -> signIn.signIn(once, "D-1", h.pin()));
        refused("DEVICE_UNKNOWN", () -> signIn.signIn(p.prove("SIGN_IN", "D-2", h.pin()), "D-1", h.pin()));   // signed for somebody else
        refused("DEVICE_CLOCK", () -> signIn.signIn(p.proveAt(System.currentTimeMillis() + 3_600_000, "SIGN_IN", "D-1", h.pin()), "D-1", h.pin()));
        // An answer that never arrived: the token before the last still works from the same phone, one before that does not.
        Session a = in(p, "D-1", h.pin()), b = renew(p, a.refreshToken()), c = renew(p, a.refreshToken());
        refused("SESSION_ENDED", () -> renew(p, b.refreshToken()));
        assertNotNull(renew(p, c.refreshToken()));
    }

    @Test @DisplayName("Shared phone: each with their own PIN; the one before can only send, and the work keeps their name")
    void sharedPhone() {
        Handover a = worker("D-1"), b = worker("D-2");
        Phone own = phone(a.code().code());
        refused("DEVICE_NOT_YOURS", () -> in(own, "D-2", b.pin()));
        Phone shared = phone(workers.codeForShared(z, owner, "test-app", "Depot 1").code());
        Session first = ready(shared, a, "804716");
        WorkerToken before = token(shared, first);
        Item left = job("", ago(Duration.ofHours(2)));   // saved by A, not sent yet
        Session second = ready(shared, b, "615093");
        assertFalse(signIn.open(before));                // A's full token stops
        Session rest = renew(shared, first.refreshToken());
        assertTrue(rest.sendOnly()); assertEquals(Set.of(), rest.permissions());
        assertTrue(signIn.open(token(shared, rest)));
        assertEquals(State.SYNCED, sync.batch(z, a.workerId(), token(shared, rest), List.of(left)).get(0).state());
        assertEquals(State.SYNCED, sync.batch(z, b.workerId(), token(shared, second), List.of(job("", Instant.now()))).get(0).state());
        assertEquals(List.of(a.workerId(), b.workerId()), Recorder.DONE.stream().map(SyncHandler.Item::person).toList());
        assertEquals(shared.id, jdbc.queryForObject("SELECT device_id FROM sync_items WHERE id = ?", UUID.class, left.id()));
        assertFalse(in(shared, "D-1", "804716").sendOnly());   // and back again
    }

    @Test @DisplayName("Three days offline: within the limit it is taken, later a supervisor decides, and the company can make the limit shorter")
    void threeDaysOffline() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        WorkerToken t = token(p, ready(p, h, "804716"));
        Item fine = job("", ago(Duration.ofHours(71))), late = job("", ago(Duration.ofHours(73)));
        List<Result> r = sync.batch(z, h.workerId(), t, List.of(late, fine));
        assertEquals(List.of(State.CONFLICT, State.SYNCED), r.stream().map(Result::state).toList());
        assertEquals("OFFLINE_TOO_LONG", r.get(0).code());
        assertEquals(1, Recorder.DONE.size());
        assertEquals("+02:00", jdbc.queryForObject("SELECT captured_offset FROM sync_items WHERE id = ?", String.class, fine.id()));

        assertEquals(late.id(), sync.waiting(z).get(0).id());
        refused("REASON_REQUIRED", () -> sync.settle(z, owner, "test-app", late.id(), true, " "));
        refused("NOT_YOURSELF", () -> sync.settle(z, h.workerId(), "test-app", late.id(), true, "mine"));
        assertEquals(State.SYNCED, sync.settle(z, owner, "test-app", late.id(), true, "Checked with the depot").state());
        assertEquals(h.workerId(), Recorder.DONE.get(1).person());   // not the supervisor
        assertEquals(State.SYNCED, sync.batch(z, h.workerId(), t, List.of(late)).get(0).state());   // what the phone hears when it asks again
        assertEquals(List.of(), sync.waiting(z));

        workers.saveSettings(z, owner, 24);
        refused("HOURS_WRONG", () -> workers.saveSettings(z, owner, 73));
        assertEquals(24, in(p, "D-1", "804716").offlineHours());
        WorkerToken t2 = new WorkerToken("test-app", p.id, UUID.randomUUID(), false);
        assertEquals(State.CONFLICT, sync.batch(z, h.workerId(), t2, List.of(job("", ago(Duration.ofHours(25))))).get(0).state());
        // Photos are never too late; somebody only looks at them.
        Result photo = sync.file(z, h.workerId(), t2, item("JOB_PHOTO", "{}", ago(Duration.ofHours(80))), new SyncHandler.File("a.jpg", "image/jpeg", new byte[]{1, 2}));
        assertEquals(State.SYNCED, photo.state()); assertTrue(photo.forReview());
    }

    @Test @DisplayName("A batch that is sent twice is done once, and each item has its own answer")
    void duplicateBatch() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        WorkerToken t = token(p, ready(p, h, "804716"));
        List<Item> all = List.of(job("", Instant.now()), job("WRONG", Instant.now()), job("MOVED_ON", Instant.now()), job("BROKEN", Instant.now()), item("INVOICE_PAYMENT", "{}", Instant.now()), item("SOMETHING", "{}", Instant.now()), job("", null), job("", Instant.now().plusSeconds(3600)));
        List<Result> one = sync.batch(z, h.workerId(), t, all);
        assertEquals(List.of(State.SYNCED, State.REJECTED, State.CONFLICT, State.PENDING_SYNC, State.REJECTED, State.REJECTED, State.REJECTED, State.CONFLICT), one.stream().map(Result::state).toList());
        assertEquals(Arrays.asList(null, "NOT_VALID", "MOVED_ON", "TRY_AGAIN", "NEVER_OFFLINE", "TYPE_UNKNOWN", "TIME_MISSING", "CLOCK_WRONG"), one.stream().map(Result::code).toList());
        List<Result> two = sync.batch(z, h.workerId(), t, all);
        assertEquals(one.stream().map(Result::state).toList(), two.stream().map(Result::state).toList());
        assertTrue(two.get(0).repeated()); assertFalse(two.get(3).repeated());   // the fault was ours, so it was tried again
        assertEquals(1, Recorder.DONE.size());
        assertEquals(1, daysOf(h.workerId()));

        // The same ID with other content, or from somebody else.
        Item other = new Item(all.get(0).id(), "JOB_DONE", all.get(1).payload(), Instant.now(), null);
        assertEquals("ID_USED", sync.batch(z, h.workerId(), t, List.of(other)).get(0).code());
        // Refused again when the supervisor tries too early, then taken; closing keeps the note for the driver.
        UUID moved = all.get(2).id(), clock = all.get(7).id();
        assertEquals(State.CONFLICT, sync.settle(z, owner, "test-app", moved, true, "Try").state());
        Recorder.movedOn = false;
        assertEquals(State.SYNCED, sync.settle(z, owner, "test-app", moved, true, "Given back").state());
        assertEquals(State.REJECTED, sync.settle(z, owner, "test-app", clock, false, "Entered by hand").state());
        assertEquals("Entered by hand", sync.batch(z, h.workerId(), t, List.of(all.get(7))).get(0).message());
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM sync_items WHERE payload IS NOT NULL AND tenant_id = ?", Integer.class, zeta.tenantId()));
        AuthResponse omega = TwoCompanies.company(registration, legal);
        refused("NOT_FOUND", () -> sync.settle(TenantId.of(omega.tenantId()), omega.userId(), "test-app", clock, false, "x"));
    }

    @Test @DisplayName("The same batch twice at the same moment, as when the signal comes and goes, is done once")
    void atOnce() throws Exception {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        WorkerToken t = token(p, ready(p, h, "804716"));
        List<Item> all = List.of(job("SLOW", Instant.now()));
        try (var two = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a = two.submit(() -> sync.batch(z, h.workerId(), t, all)); var b = two.submit(() -> sync.batch(z, h.workerId(), t, all));
            Result x = a.get().get(0), y = b.get().get(0);
            assertEquals(State.SYNCED, x.state()); assertEquals(State.SYNCED, y.state());
            assertTrue(x.repeated() ^ y.repeated());
        }
        assertEquals(1, Recorder.DONE.size());
    }

    @Test @DisplayName("After the end date nobody gets in; earlier work may still come for seven days, marked for somebody to look at")
    void afterTheEnd() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        Session s = ready(p, h, "804716");
        jdbc.update("UPDATE users SET ends_at = now() - interval '2 days' WHERE id = ?", h.workerId());   // before the job has tidied up
        refused("ACCESS_ENDED", () -> in(p, "D-1", "804716"));
        Session rest = renew(p, s.refreshToken());
        assertTrue(rest.sendOnly());
        Item earlier = job("", ago(Duration.ofDays(4))), after = job("", ago(Duration.ofDays(1)));
        List<Result> r = sync.batch(z, h.workerId(), token(p, rest), List.of(earlier, after));
        assertEquals(State.SYNCED, r.get(0).state()); assertTrue(r.get(0).forReview());
        assertEquals("AFTER_END", r.get(1).code()); assertEquals(State.REJECTED, r.get(1).state());
        assertEquals("AFTER_END", sync.waiting(z).get(0).review());
        assertEquals(State.SYNCED, sync.settle(z, owner, "test-app", earlier.id(), false, "Seen").state());
        assertEquals(1, Recorder.DONE.size());

        jdbc.update("UPDATE users SET ends_at = now() - interval '8 days' WHERE id = ?", h.workerId());
        refused("ACCESS_ENDED", () -> sync.batch(z, h.workerId(), token(p, rest), List.of(job("", ago(Duration.ofDays(9))))));
        refused("ACCESS_ENDED", () -> renew(p, rest.refreshToken()));

        // Back again: a new membership, and the old one keeps its history.
        UUID e = jdbc.queryForObject("SELECT employee_id FROM workers WHERE membership_id = ?", UUID.class, h.workerId());
        assertEquals(e, workers.candidates(z).get(0).employeeId());
        Handover again = workers.add(z, owner, new Add(e, "test-app", null, null, null, Instant.now().plus(Duration.ofDays(30))));
        assertNotEquals(h.workerId(), again.workerId());
        assertNotNull(in(phone(again.code().code()), "D-1", again.pin()));
    }

    @Test @DisplayName("Paused, without the app, or gone from the company: nothing is taken, and the phone keeps it")
    void paused() {
        Handover h = worker("D-1");
        Phone p = phone(h.code().code());
        Session s = ready(p, h, "804716");
        WorkerToken t = token(p, s);
        jdbc.update("UPDATE users SET status = 'INACTIVE' WHERE id = ?", h.workerId());
        refused("ACCESS_PAUSED", () -> renew(p, s.refreshToken()));
        refused("ACCESS_PAUSED", () -> sync.batch(z, h.workerId(), t, List.of(job("", Instant.now()))));
        jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE id = ?", h.workerId());
        workers.removeApp(z, owner, h.workerId(), "test-app", "Works in the office now");
        assertFalse(signIn.open(t));
        refused("APP_NOT_ALLOWED", () -> in(p, "D-1", "804716"));
        refused("APP_NOT_ALLOWED", () -> sync.batch(z, h.workerId(), t, List.of(job("", Instant.now()))));
    }

    @Test @DisplayName("Somebody with a web sign-in keeps it and gets a PIN beside it; they hold a seat and are not counted as a worker")
    void webToo() {
        UUID staff = TwoCompanies.person(jdbc, zeta.tenantId(), "s" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", "x", true), e = employee(zeta.tenantId(), "D-9", null);
        jdbc.update("UPDATE hr_employees SET user_id = ? WHERE id = ?", staff, e);
        Handover h = workers.add(z, owner, new Add(e, "test-app", "drv-9", null, null, null));
        assertEquals(staff, h.workerId());
        assertTrue(workers.list(z).get(0).webToo());
        assertEquals(Set.of("FUEL_DRIVER"), ready(phone(h.code().code()), h, "804716").permissions());   // nothing else of what they may do on the web
        String counted = "SELECT count(DISTINCT d.membership_id)::int FROM worker_activity_days d JOIN users u ON u.id = d.membership_id AND u.member_type = 'WORKER' WHERE d.tenant_id = ?";
        assertEquals(0, jdbc.queryForObject(counted, Integer.class, zeta.tenantId()));
        Handover w = worker("D-1");
        ready(phone(w.code().code()), w, "615093");
        assertEquals(1, jdbc.queryForObject(counted, Integer.class, zeta.tenantId()));
    }
}
