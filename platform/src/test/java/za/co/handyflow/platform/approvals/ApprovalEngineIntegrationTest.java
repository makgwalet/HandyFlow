package za.co.handyflow.platform.approvals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.event.TransactionalEventListener;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.approvals.application.internal.ApprovalEngineService;
import za.co.handyflow.platform.approvals.application.internal.AutomaticApprovals;
import za.co.handyflow.platform.approvals.domain.model.ApprovalDelegation;
import za.co.handyflow.platform.approvals.domain.model.ApprovalRule.ApprovalMode;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalDelegationRepository;
import za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse;
import za.co.handyflow.platform.approvals.dto.ApprovalRuleRequest;
import za.co.handyflow.platform.approvals.dto.ApprovalStepResponse;
import za.co.handyflow.platform.approvals.dto.ChainEntryInput;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The approval engine on a real database. Every module's approvals go through it. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Import(ApprovalEngineIntegrationTest.Completions.class)
@Testcontainers(disabledWithoutDocker = true)
class ApprovalEngineIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    /** What the listeners of other modules would get. */
    static class Completions {
        final Queue<ApprovalCompletedEvent> all = new ConcurrentLinkedQueue<>();
        @TransactionalEventListener void on(ApprovalCompletedEvent e) { all.add(e); }
        List<String> of(UUID request) { return all.stream().filter(e -> e.approvalRequestId().equals(request)).map(ApprovalCompletedEvent::outcome).toList(); }
    }

    static final int REPEATS = 200;

    @Autowired JdbcTemplate jdbc;
    @Autowired ApprovalEngineService engine;
    @Autowired AutomaticApprovals automatic;
    @Autowired ApprovalDelegationRepository delegations;
    @Autowired Completions completions;

    final UUID ann = UUID.randomUUID(), ben = UUID.randomUUID(), cas = UUID.randomUUID();
    UUID t;
    TenantId tenant;

    @BeforeEach void aCompany() {
        t = tenant();
        tenant = TenantId.of(t);
    }

    // ── Two at the same moment ───────────────────────────────────────────────────

    @Test @DisplayName("everybody must approve and the last two do so at the same moment: approved, and completed once, 200 times")
    void lastTwoAtOnce() throws Exception {
        List<String> wrong = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int n = 0; n < REPEATS; n++) {
                var r = ask(ApprovalMode.PARALLEL_ALL, ann, ben);
                atOnce(pool, () -> act(r, 0, ann, "APPROVE"), () -> act(r, 1, ben, "APPROVE"));
                String now = state(r) + " completed " + completions.of(r.id());
                if (!now.equals("APPROVED completed [APPROVED]")) wrong.add(now);
            }
        }
        assertEquals(List.of(), wrong, wrong.size() + " of " + REPEATS + " went wrong");
    }

    @Test @DisplayName("one approval is enough and two people give it at the same moment: one counts, the other is told, completed once, 200 times")
    void eitherOfTwoAtOnce() throws Exception {
        List<String> wrong = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int n = 0; n < REPEATS; n++) {
                var r = ask(ApprovalMode.PARALLEL_ANY_ONE, ann, ben);
                var said = atOnce(pool, () -> act(r, 0, ann, "APPROVE"), () -> act(r, 1, ben, "REJECT"));
                String now = state(r) + " " + completions.of(r.id()) + " " + said.stream().filter(s -> !s.equals("ok")).toList();
                // Whoever was first decides: an approval ends it; a rejection leaves it to the other.
                if (!now.equals("APPROVED [APPROVED] [APPROVAL_CLASH]") && !now.equals("APPROVED [APPROVED] []")) wrong.add(now);
            }
        }
        assertEquals(List.of(), wrong, wrong.size() + " of " + REPEATS + " went wrong");
    }

    @Test @DisplayName("the same person presses twice at the same moment: one counts, completed once")
    void sameStepTwice() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int n = 0; n < 50; n++) {
                var r = ask(ApprovalMode.SEQUENTIAL, ann);
                var said = new ArrayList<>(atOnce(pool, () -> act(r, 0, ann, "APPROVE"), () -> act(r, 0, ann, "APPROVE")));
                assertTrue(said.remove("ok"));
                assertEquals(List.of("ALREADY_ACTED"), said);
                assertEquals(List.of("APPROVED"), completions.of(r.id()));
            }
        }
    }

    @Test @DisplayName("a rejected request is sent again twice at the same moment: one new request")
    void resubmitTwice() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int n = 0; n < 50; n++) {
                var r = ask(ApprovalMode.SEQUENTIAL, ann);
                act(r, 0, ann, "REJECT");
                var said = new ArrayList<>(atOnce(pool, () -> engine.resubmit(tenant, r.id(), cas, Map.of()), () -> engine.resubmit(tenant, r.id(), cas, Map.of())));
                assertTrue(said.remove("ok"));
                assertEquals(List.of("APPROVAL_CLASH"), said);
                assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM approval_requests WHERE resubmitted_from_id = ?", Integer.class, r.id()));
            }
        }
    }

    @Test @DisplayName("a request that somebody else holds for too long answers after a few seconds and changes nothing")
    void doesNotWaitForEver() throws Exception {
        var r = ask(ApprovalMode.SEQUENTIAL, ann);
        try (var c = java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
            c.setAutoCommit(false);
            try (var s = c.prepareStatement("SELECT id FROM approval_requests WHERE id = ? FOR UPDATE")) {
                s.setObject(1, r.id());
                s.executeQuery();
                assertEquals("APPROVAL_BUSY", refused(() -> act(r, 0, ann, "APPROVE")));
            }
            c.rollback();
        }
        assertEquals("IN_PROGRESS", state(r));
        act(r, 0, ann, "APPROVE");
        assertEquals("APPROVED", state(r));
    }

    // ── Each mode ────────────────────────────────────────────────────────────────

    @Test @DisplayName("one after the other: only in order, and the first rejection ends it")
    void sequential() {
        var r = ask(ApprovalMode.SEQUENTIAL, ann, ben);
        assertEquals("OUT_OF_ORDER", refused(() -> act(r, 1, ben, "APPROVE")));
        assertEquals("IN_PROGRESS", act(r, 0, ann, "APPROVE").status());
        assertEquals(List.of(), completions.of(r.id()));
        assertEquals("APPROVED", act(r, 1, ben, "APPROVE").status());
        assertEquals(List.of("APPROVED"), completions.of(r.id()));

        var no = ask(ApprovalMode.SEQUENTIAL, ann, ben);
        assertEquals("REJECTED", act(no, 0, ann, "REJECT").status());
        assertEquals("APPROVAL_CLASH", refused(() -> act(no, 1, ben, "APPROVE")));
        assertEquals(List.of("REJECTED"), completions.of(no.id()));
    }

    @Test @DisplayName("everybody, in any order: approved when all have, rejected as soon as one does")
    void everybody() {
        var r = ask(ApprovalMode.PARALLEL_ALL, ann, ben, cas);
        act(r, 2, cas, "APPROVE");
        act(r, 0, ann, "APPROVE");
        assertEquals("ALREADY_ACTED", refused(() -> act(r, 0, ann, "APPROVE")));
        assertEquals("APPROVED", act(r, 1, ben, "APPROVE").status());
        assertEquals(List.of("APPROVED"), completions.of(r.id()));

        var no = ask(ApprovalMode.PARALLEL_ALL, ann, ben);
        assertEquals("REJECTED", act(no, 1, ben, "REJECT").status());
        assertEquals("APPROVAL_CLASH", refused(() -> act(no, 0, ann, "APPROVE")));
    }

    @Test @DisplayName("one is enough: the first approval ends it; rejected only when all reject")
    void anyone() {
        var r = ask(ApprovalMode.PARALLEL_ANY_ONE, ann, ben);
        act(r, 0, ann, "REJECT");
        var done = act(r, 1, ben, "APPROVE");
        assertEquals("APPROVED", done.status());

        var first = ask(ApprovalMode.PARALLEL_ANY_ONE, ann, ben);
        assertEquals(List.of("APPROVED", "SKIPPED"), act(first, 0, ann, "APPROVE").steps().stream().map(ApprovalStepResponse::status).toList());
        var e = assertThrows(HandyFlowException.class, () -> act(first, 1, ben, "APPROVE"));
        assertEquals("Someone else just acted on this", e.getMessage());
        assertEquals(409, e.getStatus().value());

        var no = ask(ApprovalMode.PARALLEL_ANY_ONE, ann, ben);
        assertEquals("IN_PROGRESS", act(no, 0, ann, "REJECT").status());
        assertEquals("REJECTED", act(no, 1, ben, "REJECT").status());
        assertEquals(List.of("REJECTED"), completions.of(no.id()));
    }

    // ── Who may act ──────────────────────────────────────────────────────────────

    @Test @DisplayName("a stand-in may act on the days and for the module of the delegation, and on no other")
    void delegation() {
        LocalDate today = LocalDate.now();
        delegate(ann, ben, today.minusDays(5), today.minusDays(1), null);
        delegate(ann, ben, today.plusDays(1), null, null);
        delegate(ann, ben, today, today, "ap");
        var r = ask(ApprovalMode.SEQUENTIAL, ann);
        assertEquals("NOT_AUTHORIZED", refused(() -> act(r, 0, ben, "APPROVE")));
        delegate(ann, ben, today, today, "test");
        assertEquals("NOT_AUTHORIZED", refused(() -> act(r, 0, cas, "APPROVE")));
        assertEquals("APPROVED", act(r, 0, ben, "APPROVE").status());

        var again = ask(ApprovalMode.SEQUENTIAL, ann);
        jdbc.update("UPDATE approval_delegations SET active = false WHERE tenant_id = ?", t);
        assertEquals("NOT_AUTHORIZED", refused(() -> act(again, 0, ben, "APPROVE")));
    }

    @Test @DisplayName("a permission step needs the permission; who prepared it may not approve it; the next step needs another person")
    void roleExclusionAndPreviousApprover() {
        var chain = List.of(new ChainEntryInput("ROLE", "TEST_APPROVE", null, false), new ChainEntryInput("ROLE", "TEST_APPROVE", null, true));
        var r = engine.submitAdHoc(tenant, "test", "THING", UUID.randomUUID(), cas, ApprovalMode.SEQUENTIAL, chain, Map.of("excludedActors", List.of(cas.toString())));
        UUID one = r.steps().get(0).id(), two = r.steps().get(1).id();
        List<String> may = List.of("TEST_APPROVE");
        assertEquals("NOT_AUTHORIZED", refused(() -> engine.actOnStep(tenant, one, ann, List.of("OTHER"), "APPROVE", null, null)));
        assertEquals("EXCLUDED_ACTOR", refused(() -> engine.actOnStep(tenant, one, cas, may, "APPROVE", null, null)));
        engine.actOnStep(tenant, one, ann, may, "APPROVE", null, null);
        assertEquals("SAME_APPROVER", refused(() -> engine.actOnStep(tenant, two, ann, may, "APPROVE", null, null)));
        assertEquals("INVALID_DECISION", refused(() -> engine.actOnStep(tenant, two, ben, may, "PERHAPS", null, null)));
        assertEquals("APPROVED", engine.actOnStep(tenant, two, ben, may, "APPROVE", null, null).status());
    }

    @Test @DisplayName("a link works once, not after its time, and only for somebody outside the company")
    void links() {
        String good = link(), late = link();
        jdbc.update("UPDATE approval_steps SET token_expires_at = now() - interval '1 minute' WHERE public_token = ?", late);
        assertEquals("This approval link has expired", assertThrows(HandyFlowException.class, () -> engine.actOnPublicStep(late, "APPROVE", null, null)).getMessage());
        assertEquals("APPROVED", engine.actOnPublicStep(good, "APPROVE", null, "1.2.3.4").status());
        assertEquals("This approval link has already been used", assertThrows(HandyFlowException.class, () -> engine.actOnPublicStep(good, "APPROVE", null, null)).getMessage());
        assertEquals("INVALID_TOKEN", refused(() -> engine.actOnPublicStep("nothing", "APPROVE", null, null)));
        String staff = ask(ApprovalMode.SEQUENTIAL, ann).steps().get(0).publicToken();
        assertEquals("UNSUPPORTED_STEP_TYPE", refused(() -> engine.actOnPublicStep(staff, "APPROVE", null, null)));
    }

    @Test @DisplayName("another company's request is not found: not to act on, not to send again, not in the list of what waits")
    void otherCompany() {
        var mine = ask(ApprovalMode.SEQUENTIAL, ann);
        var rejected = ask(ApprovalMode.SEQUENTIAL, ann);
        act(rejected, 0, ann, "REJECT");
        TenantId other = TenantId.of(tenant());
        assertThrows(ResourceNotFoundException.class, () -> engine.actOnStep(other, mine.steps().get(0).id(), ann, List.of(), "APPROVE", null, null));
        assertThrows(ResourceNotFoundException.class, () -> engine.resubmit(other, rejected.id(), ann, Map.of()));
        assertEquals("REJECTED", state(rejected));
        assertEquals(List.of(mine.steps().get(0).id()), engine.getMyPendingSteps(tenant, ann, List.of("X")).stream().map(ApprovalStepResponse::id).toList());
        assertEquals(List.of(), engine.getMyPendingSteps(other, ann, List.of("X")));
    }

    @Test @DisplayName("sending again: only after a rejection, and the old one stays rejected history")
    void resubmit() {
        var r = ask(ApprovalMode.SEQUENTIAL, ann);
        assertEquals("NOT_RESUBMITTABLE", refused(() -> engine.resubmit(tenant, r.id(), cas, Map.of())));
        act(r, 0, ann, "REJECT");
        var next = engine.resubmit(tenant, r.id(), cas, Map.of());
        assertEquals(r.id(), next.resubmittedFromId());
        assertEquals("RESUBMITTED", state(r));
        assertEquals("APPROVED", next.status());   // no rule for this kind of thing
    }

    // ── Rules ────────────────────────────────────────────────────────────────────

    @Test @DisplayName("a rule whose approver nobody can act for is refused, also when an existing rule is changed")
    void rulesThatCannotWork() {
        var e = assertThrows(HandyFlowException.class, () -> rule("test", "THING", null, "[{\"type\":\"MANAGER_OF_SUBMITTER\"}]"));
        assertEquals("Approval by the manager of the person who submits is not available yet. Choose a permission or a person.", e.getMessage());
        for (String chain : List.of("[{\"type\":\"EXTERNAL_CONTACT\",\"value\":\"a@b.c\"}]", "[{\"type\":\"BOSS\",\"value\":\"x\"}]", "[{\"value\":\"x\"}]", "[{\"type\":\"ROLE\",\"value\":\" \"}]",
                "[{\"type\":\"USER\",\"value\":\"ann\"}]", "[{\"type\":\"ROLE\",\"value\":\"A\"},{\"type\":\"MANAGER_OF_SUBMITTER\"}]"))
            assertEquals("APPROVER_NOT_AVAILABLE", refused(() -> rule("test", "THING", null, chain)), chain);
        assertEquals("INVALID_RULE_JSON", refused(() -> rule("test", "THING", null, "[]")));
        UUID ok = rule("test", "THING", null, "[{\"type\":\"USER\",\"value\":\"" + ann + "\"}]");
        assertEquals("APPROVER_NOT_AVAILABLE", refused(() -> engine.updateRule(tenant, ok, request("test", "THING", null, "[{\"type\":\"MANAGER_OF_SUBMITTER\"}]"))));
        assertEquals("IN_PROGRESS", engine.submit(tenant, "test", "THING", UUID.randomUUID(), cas, Map.of()).status());
    }

    @Test @DisplayName("the list of documents without a rule: always without one, sometimes when a rule fits only some")
    void automatic() {
        String chain = "[{\"type\":\"ROLE\",\"value\":\"X\"}]";
        // The rules that every company starts with ask only above an amount for bills and credit notes.
        assertEquals(List.of("ap BILL false", "ap CREDIT_NOTE false", "invoicing CREDIT_NOTE false", "supplychain REQUISITION true", "supplychain PO_AMENDMENT true", "fuel REQUISITION true", "fuel PURCHASE_ORDER true", "fuel PRICE true", "fuel DISPATCH true"), list());
        rule("supplychain", "REQUISITION", null, chain);
        rule("fuel", "PRICE", "{\"totalAmount\":{\">=\":1000}}", chain);
        rule("fuel", "DISPATCH", null, "[{\"type\":\"ROLE\",\"value\":\"X\",\"condition\":{\"litresDispensed\":{\">=\":500}}}]");
        rule("ap", "BILL", null, chain);
        assertEquals(List.of("ap CREDIT_NOTE false", "invoicing CREDIT_NOTE false", "supplychain PO_AMENDMENT true", "fuel REQUISITION true", "fuel PURCHASE_ORDER true", "fuel PRICE false", "fuel DISPATCH false"), list());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    interface Act { void run(); }

    /** Runs both at the same moment; "ok", or the code it was refused with. */
    private static List<String> atOnce(ExecutorService pool, Act a, Act b) throws Exception {
        var gate = new CyclicBarrier(2);
        List<Future<String>> both = new ArrayList<>();
        for (Act x : List.of(a, b)) both.add(pool.submit(() -> {
            gate.await();
            try { x.run(); return "ok"; }
            catch (HandyFlowException e) { return e.getErrorCode(); }
        }));
        return List.of(both.get(0).get(), both.get(1).get());
    }

    private static ChainEntryInput person(UUID id) { return new ChainEntryInput("USER", id.toString(), null, false); }

    private ApprovalRequestResponse ask(ApprovalMode mode, UUID... people) {
        return engine.submitAdHoc(tenant, "test", "THING", UUID.randomUUID(), cas, mode, java.util.Arrays.stream(people).map(ApprovalEngineIntegrationTest::person).toList(), Map.of());
    }

    private ApprovalRequestResponse act(ApprovalRequestResponse r, int step, UUID who, String decision) { return engine.actOnStep(tenant, r.steps().get(step).id(), who, List.of(), decision, null, null); }

    private String link() {
        return engine.submitAdHoc(tenant, "test", "THING", UUID.randomUUID(), cas, ApprovalMode.SEQUENTIAL, List.of(new ChainEntryInput("EXTERNAL_CONTACT", "a@b.c", "A", false)), Map.of()).steps().get(0).publicToken();
    }

    private void delegate(UUID from, UUID to, LocalDate start, LocalDate end, String module) { delegations.save(ApprovalDelegation.create(t, from, to, start, end, module, "Leave")); }

    private static ApprovalRuleRequest request(String module, String type, String conditions, String chain) { return new ApprovalRuleRequest(module, type, "Rule", 10, conditions, "SEQUENTIAL", chain, true); }

    private UUID rule(String module, String type, String conditions, String chain) { return engine.createRule(tenant, request(module, type, conditions, chain)).id(); }

    private List<String> list() { return automatic.of(tenant).stream().map(a -> a.module() + " " + a.entityType() + " " + a.always()).toList(); }

    private static String refused(org.junit.jupiter.api.function.Executable e) { return assertThrows(HandyFlowException.class, e).getErrorCode(); }

    private String state(ApprovalRequestResponse r) { return jdbc.queryForObject("SELECT status FROM approval_requests WHERE id = ?", String.class, r.id()); }

    private UUID tenant() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status, document_code) VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'ZETA')", id, id, "Firm " + id, "v" + id, id + "@example.com");
        return id;
    }
}
