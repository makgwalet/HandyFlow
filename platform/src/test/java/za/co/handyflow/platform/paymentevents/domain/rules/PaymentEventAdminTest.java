package za.co.handyflow.platform.paymentevents.domain.rules;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Payment event intake, part 2 (1014): managing endpoints and the queue. Rules, migration and wiring. */
class PaymentEventAdminTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/paymentevents/";
    private static String read(String p) throws Exception { return Files.readString(Path.of(p)); }
    private static String strip(String s) { return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("--[^\n]*", "").replaceAll("//[^\n]*", ""); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static String ep(String provider, String label, String scheme, String sig, String ts, String id, String type, String ref) {
        return PaymentEventRules.endpointProblem(provider, label, scheme, sig, ts, id, type, ref);
    }

    @Test
    void anEndpointNeedsAProviderSchemeHeadersAndAnEventIdField() {
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", null, "data.id", "type", "data.reference")).isNull();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", "  ", "data.id", " ", "")).isNull();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_TIMESTAMPED", "X-Signature", "X-Time", "id", null, null)).isNull();
        assertThat(ep("payfast", "Live", "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", " ", "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", null, "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "x".repeat(101), "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "x".repeat(100), "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null)).isNull();
        assertThat(ep("PAYFAST", "a\u0007b", "HMAC_SHA256_BODY", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "NONE", "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", null, "X-Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X Signature", null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", null, null, "id", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_TIMESTAMPED", "X-Signature", null, "id", null, null)).isEqualTo("This scheme needs the name of the header that carries the time.");
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", "X-Time", "id", null, null)).isEqualTo("A time header is only used with HMAC_SHA256_TIMESTAMPED.");
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_TIMESTAMPED", "X-Signature", "x-signature", "id", null, null)).isEqualTo("The time header and the signature header must be different.");
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", null, null, null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", null, "a..b", null, null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", null, "id", "t[0]", null) != null).isTrue();
        assertThat(ep("PAYFAST", "Live", "HMAC_SHA256_BODY", "X-Signature", null, "id", null, "a b") != null).isTrue();
        assertThat(PaymentEventRules.blankToNull("  ")).isNull();
        assertThat(PaymentEventRules.blankToNull(" a ")).isEqualTo("a");
    }

    @Test
    void closingAnEventNeedsAnOpenEventAnOutcomeAndANote() {
        String ok = "Matched to invoice by hand";
        assertThat(PaymentEventRules.resolveProblem("UNMATCHED", "DONE", ok)).isNull();
        assertThat(PaymentEventRules.resolveProblem("CONTRADICTORY", "IGNORED", ok)).isNull();
        assertThat(PaymentEventRules.resolveProblem("RECEIVED", "DONE", ok)).isNull();
        assertThat(PaymentEventRules.resolveProblem("DONE", "DONE", ok)).isEqualTo("This event has already been closed.");
        assertThat(PaymentEventRules.resolveProblem("IGNORED", "DONE", ok)).isEqualTo("This event has already been closed.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "RECEIVED", ok)).isEqualTo("Close an event as DONE (handled by hand) or IGNORED.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", null, ok)).isEqualTo("Close an event as DONE (handled by hand) or IGNORED.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "short")).isEqualTo("Say what was done, in at least 10 characters.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "123456789")).isEqualTo("Say what was done, in at least 10 characters.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "1234567890")).isNull();
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "          ")).isEqualTo("Say what was done, in at least 10 characters.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", null)).isEqualTo("Say what was done, in at least 10 characters.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "x".repeat(500))).isNull();
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "x".repeat(501))).isEqualTo("The note can be at most 500 characters.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "paid, card 4111111111111 seen")).isEqualTo("Do not type ID, card or account numbers in the note.");
        assertThat(PaymentEventRules.resolveProblem("FAILED", "DONE", "ref 123456789012 only")).isNull();
        assertThat(PaymentEventRules.validHandling("FAILED")).isTrue();
        assertThat(PaymentEventRules.validHandling("failed")).isFalse();
        assertThat(PaymentEventRules.validHandling(null)).isFalse();
    }

    @Test
    void tokensAndSecretsAreLongRandomAndInTheExpectedShape() {
        SecureRandom r = new SecureRandom();
        String t = PaymentEventRules.newToken(r), s = PaymentEventRules.newSecret(r);
        assertThat(PaymentEventRules.validToken(t)).isTrue();
        assertThat(t.length() == 37).isTrue();
        assertThat(s.startsWith("hfps_") && s.length() == 48).isTrue();
        assertThat(s.substring(5).matches("[A-Za-z0-9_-]{43}")).isTrue();
        assertThat(PaymentEventRules.newToken(r).equals(t)).isFalse();
        assertThat(PaymentEventRules.newSecret(r).equals(s)).isFalse();
        assertThat(t.substring(0, 12).length() == 12).isTrue();
    }

    @Test
    void theMigrationAddsOneSensitiveRightForCompanyAdminsOnly() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1505__payment_events_manage_right.sql"));
        assertThat(m.contains("'PAYMENT_EVENTS_MANAGE'")).isTrue();
        assertThat(m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(m.contains("sensitivity = 'SENSITIVE'") && m.contains("requires_second_person = false") && m.contains("grantable_by = 'MODULE_ADMIN'")).isTrue();
        assertThat(m.contains("r.name = 'ADMIN'")).isTrue();
        assertThat(m.contains("SET token_version = t.token_version + 1")).isTrue();
        assertThat(m.contains("NOT EXISTS (SELECT 1 FROM role_permissions x")).isTrue();
        assertThat(count(m, "INSERT INTO permissions")).isEqualTo(1);
    }

    @Test
    void theServiceNeverKeepsOrLogsTheTokenOrSecretAndStaysInTheCompany() throws Exception {
        String s = strip(read(ROOT + "application/internal/PaymentEventAdminService.java"));
        assertThat(s.contains("PaymentEventRules.sha256Hex(token)") && s.contains("encryption.encrypt(secret)") && s.contains("token.substring(0, 12)")).isTrue();
        assertThat(s.contains("secret_enc = ?") && s.contains("status = 'ACTIVE'")).isTrue();
        assertThat(s.contains("new Created(one(t, id), token, secret)") && s.contains("new Created(one(t, id), null, secret)")).isTrue();
        assertThat(s.contains("if (active != null && active >= PaymentEventRules.MAX_ACTIVE_ENDPOINTS)")).isTrue();
        assertThat(count(s, "encryption.encrypt(secret)")).isEqualTo(2);
        assertThat(s.contains("SET pending_secret_enc = ?, rotation_requested_by = ?, rotation_requested_at = now() WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE' AND pending_secret_enc IS NULL")).isTrue();
        assertThat(s.contains("new Created(one(t, id), null, secret)")).isTrue();
        for (String line : s.split("\n")) if (line.contains("log.") || line.contains("audit(")) assertThat(line.contains("token") || line.contains("secret(") || line.contains("Secret()") || line.contains("redacted")).isFalse();
        for (String line : s.split("\n")) if ((line.contains("FROM payment_event") || line.contains("UPDATE payment_event")) && !line.contains("INSERT")) assertThat(line.contains("tenant_id = ?")).isTrue();
        assertThat(s.contains("PAYMENT_ENDPOINT_CREATED") && s.contains("PAYMENT_ENDPOINT_SECRET_REQUESTED") && s.contains("PAYMENT_ENDPOINT_REVOKED") && s.contains("PAYMENT_EVENT_CLOSED")).isTrue();
        assertThat(count(s, "need(actor)")).isEqualTo(6);
        assertThat(count(s, "need(approver)")).isEqualTo(1);
        assertThat(s.contains("FOR UPDATE") && s.contains("PaymentEventRules.resolveProblem(cur.get(0), outcome, note)")).isTrue();
        assertThat(s.contains("DELETE FROM")).isFalse();
        assertThat(s.contains("handled_by = ?, handled_at = now(), handled_note = ?")).isTrue();
        assertThat(s.contains("UPDATE payments") || s.contains("journal") || s.contains("ledger")).isFalse();
        assertThat(s.contains("redacted_body") && s.indexOf("redacted_body") > s.indexOf("public EventDetail event(")).isTrue();
        String list = s.substring(s.indexOf("public List<EventRow> events("), s.indexOf("public EventDetail event("));
        assertThat(list.contains("redacted_body")).isFalse();
        assertThat(list.contains("handling IN ('UNMATCHED', 'FAILED', 'CONTRADICTORY')")).isTrue();
        assertThat(list.contains("Math.min(limit, 200)")).isTrue();
    }

    @Test
    void everyEndpointNeedsTheRightAndTheSecretResponsesAreNotCached() throws Exception {
        String c = strip(read(ROOT + "api/PaymentEventController.java"));
        assertThat(c.contains("MANAGE = \"hasAuthority('PAYMENT_EVENTS_MANAGE')\"")).isTrue();
        int mappings = count(c, "@GetMapping(") + count(c, "@PostMapping(") + count(c, "@PutMapping(");
        assertThat(mappings).isEqualTo(11);
        assertThat(count(c, "@PutMapping(")).isEqualTo(1);
        assertThat(count(c, "@PreAuthorize(MANAGE)")).isEqualTo(9);
        assertThat(count(c, "@PreAuthorize(APPROVE)")).isEqualTo(1);
        assertThat(count(c, "@PreAuthorize(APPLY)")).isEqualTo(1);
        assertThat(c.contains("APPROVE = \"hasAuthority('PAYMENT_EVENTS_APPROVE')\"")).isTrue();
        assertThat(c.contains("@RequestMapping(\"/api/v1/platform/payment-events\")")).isTrue();
        assertThat(c.contains("\"Cache-Control\", \"no-store\"")).isTrue();
        assertThat(count(c, "return noStore(")).isEqualTo(11);
        assertThat(count(c, "TenantContext.getCurrentUserId()")).isEqualTo(8);
        assertThat(count(c, "TenantContext.getTenantIdAsObject()")).isEqualTo(11);
        assertThat(c.contains("@DeleteMapping") || c.contains("@PatchMapping")).isFalse();
    }

    @Test
    void theAdminPathsStayPrivate() throws Exception {
        String sec = read("src/main/java/za/co/handyflow/platform/config/SecurityConfig.java");
        assertThat(sec.contains("/api/v1/platform/payment-events")).isFalse();
        assertThat(sec.contains("paymentevents")).isFalse();
        assertThat(Files.exists(Path.of(ROOT + "api/PaymentEventPublicController.java"))).isTrue();
    }

    // ── patch 1016: a second person approves ─────────────────────────────────────────────────────────────────

    @Test
    void theApproverMustBeSomeoneElse() {
        java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
        assertThat(PaymentEventRules.approvalProblem(a, b)).isNull();
        assertThat(PaymentEventRules.approvalProblem(a, a)).isEqualTo("A second person must approve this; you asked for it.");
        assertThat(PaymentEventRules.approvalProblem(a, null)).isEqualTo("Your user could not be identified.");
        assertThat(PaymentEventRules.approvalProblem(null, b)).isNull();
    }

    @Test
    void theApprovalMigrationKeepsOldEndpointsAndAddsASecondPersonRight() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1506__payment_event_endpoint_approval.sql"));
        assertThat(m.contains("CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'REVOKED'))")).isTrue();
        assertThat(m.contains("ALTER COLUMN status TYPE VARCHAR(20)")).isTrue();
        assertThat(m.contains("ADD CONSTRAINT chk_pee_revoked CHECK (status <> 'REVOKED' OR revoked_at IS NOT NULL)")).isTrue();
        assertThat(m.contains("CHECK ((pending_secret_enc IS NULL) = (rotation_requested_by IS NULL))")).isTrue();
        assertThat(m.contains("CHECK (approved_by IS NULL OR approved_by IS DISTINCT FROM created_by)")).isTrue();
        assertThat(m.contains("'PAYMENT_EVENTS_APPROVE'") && m.contains("requires_second_person = true") && m.contains("sensitivity = 'SENSITIVE'")).isTrue();
        assertThat(m.contains("r.name = 'ADMIN'") && m.contains("SET token_version = t.token_version + 1")).isTrue();
        assertThat(m.contains("UPDATE payment_event_endpoints")).isFalse();
        assertThat(m.contains("SET status")).isFalse();
    }

    @Test
    void theServiceMakesNothingLiveUntilASecondPersonApproves() throws Exception {
        String s = strip(read(ROOT + "application/internal/PaymentEventAdminService.java"));
        assertThat(s.contains("?, ?, 'PENDING_APPROVAL')")).isTrue();
        assertThat(s.contains("status IN ('ACTIVE', 'PENDING_APPROVAL')")).isTrue();
        String ap = s.substring(s.indexOf("public EndpointView approve("), s.indexOf("public EndpointView revoke("));
        assertThat(count(ap, "PaymentEventRules.approvalProblem(")).isEqualTo(2);
        assertThat(ap.contains("approvalProblem((UUID) r.get(0)[1], approver)")).isTrue();
        assertThat(ap.contains("approvalProblem((UUID) r.get(0)[2], approver)")).isTrue();
        assertThat(ap.contains("FOR UPDATE")).isTrue();
        assertThat(ap.contains("SET secret_enc = pending_secret_enc, pending_secret_enc = NULL, rotation_requested_by = NULL, rotation_requested_at = NULL")).isTrue();
        assertThat(ap.contains("status = 'ACTIVE', approved_by = ?, approved_at = now()")).isTrue();
        assertThat(ap.contains("AND status = 'PENDING_APPROVAL'")).isTrue();
        assertThat(ap.contains("HttpStatus.FORBIDDEN")).isTrue();
        assertThat(ap.contains("Nothing is waiting for approval")).isTrue();
        String rot = s.substring(s.indexOf("public Created rotateSecret("), s.indexOf("public EndpointView approve("));
        assertThat(rot.contains("SET secret_enc")).isFalse();
        assertThat(rot.contains("pending_secret_enc = ?")).isTrue();
        assertThat(rot.contains("if (e.newSecretWaiting())")).isTrue();
        String rev = s.substring(s.indexOf("public EndpointView revoke("), s.indexOf("public List<EventRow> events("));
        assertThat(rev.contains("pending_secret_enc = NULL, rotation_requested_by = NULL, rotation_requested_at = NULL")).isTrue();
        assertThat(rev.contains("if (\"REVOKED\".equals(e.status()))")).isTrue();
        assertThat(s.contains("audit(t, approver, \"PAYMENT_ENDPOINT_APPROVED\"") && s.contains("audit(t, approver, \"PAYMENT_ENDPOINT_SECRET_APPROVED\"") && s.contains("PAYMENT_ENDPOINT_SECRET_REQUESTED")).isTrue();
        // the intake still only uses an active endpoint and its live secret
        String in = strip(read(ROOT + "application/internal/PaymentEventIntakeService.java"));
        assertThat(in.contains("status = 'ACTIVE'") && in.contains("secret_enc") && !in.contains("pending_secret_enc")).isTrue();
    }

    // ── patch 1018: matching ─────────────────────────────────────────────────────────────────────────────────

    @Test
    void oneOwnerMatchesNoOwnerOrManyOwnersDoNot() {
        PaymentEventRules.MatchDecision one = PaymentEventRules.decide("REF-1", java.util.List.of("EVENTS"));
        assertThat(one.handling()).isEqualTo("MATCHED");
        assertThat(one.module()).isEqualTo("EVENTS");
        assertThat(one.note()).isNull();
        assertThat(PaymentEventRules.decide("REF-1", java.util.List.of("EVENTS", "EVENTS")).handling()).isEqualTo("MATCHED");
        assertThat(PaymentEventRules.decide("REF-1", java.util.List.of()).handling()).isEqualTo("UNMATCHED");
        assertThat(PaymentEventRules.decide("REF-1", null).handling()).isEqualTo("UNMATCHED");
        PaymentEventRules.MatchDecision two = PaymentEventRules.decide("REF-1", java.util.List.of("EVENTS", "POS"));
        assertThat(two.handling()).isEqualTo("UNMATCHED");
        assertThat(two.module()).isNull();
        assertThat(two.note()).isEqualTo("More than one module claimed the payment reference; a person must decide.");
        assertThat(PaymentEventRules.decide(null, java.util.List.of("EVENTS")).handling()).isEqualTo("UNMATCHED");
        assertThat(PaymentEventRules.decide("  ", java.util.List.of("EVENTS")).handling()).isEqualTo("UNMATCHED");
        assertThat(PaymentEventRules.decide(null, java.util.List.of("EVENTS")).note()).isEqualTo("The event has no payment reference.");
    }

    @Test
    void moduleCodesAndTheNewStateAreChecked() {
        assertThat(PaymentEventRules.validModule("EVENTS")).isTrue();
        assertThat(PaymentEventRules.validModule("POS_2")).isTrue();
        assertThat(PaymentEventRules.validModule("events")).isFalse();
        assertThat(PaymentEventRules.validModule("E")).isFalse();
        assertThat(PaymentEventRules.validModule("2EVENTS")).isFalse();
        assertThat(PaymentEventRules.validModule(null)).isFalse();
        assertThat(PaymentEventRules.validModule("A".repeat(41))).isFalse();
        assertThat(PaymentEventRules.validHandling("MATCHED")).isTrue();
        assertThat(PaymentEventRules.NEEDS_ATTENTION.contains("MATCHED")).isFalse();
        // a matched event can still be closed by a person, and a closed one cannot
        assertThat(PaymentEventRules.resolveProblem("MATCHED", "DONE", "Handled by hand today")).isNull();
        assertThat(PaymentEventRules.MAX_MATCH_ATTEMPTS).isEqualTo(5);
    }

    @Test
    void theMigrationAddsTheMatchedStateAndKeepsTheEventUnchangeable() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1507__payment_event_matching.sql"));
        assertThat(m.contains("CHECK (handling IN ('RECEIVED', 'MATCHED', 'UNMATCHED', 'FAILED', 'CONTRADICTORY', 'DONE', 'IGNORED'))")).isTrue();
        assertThat(m.contains("DROP CONSTRAINT IF EXISTS payment_events_handling_check")).isTrue();
        assertThat(m.contains("CHECK (handling <> 'MATCHED' OR (matched_module IS NOT NULL AND matched_at IS NOT NULL))")).isTrue();
        assertThat(m.contains("matched_module ~ '^[A-Z][A-Z0-9_]{1,39}$'")).isTrue();
        assertThat(m.contains("match_attempts SMALLINT NOT NULL DEFAULT 0 CHECK (match_attempts >= 0)")).isTrue();
        assertThat(count(m, "ADD COLUMN IF NOT EXISTS")).isEqualTo(4);
        assertThat(m.contains("DELETE") || m.contains("DROP TABLE") || m.contains("TRIGGER")).isFalse();
    }

    @Test
    void matchingOnlyRecordsAnOwnerAndNeverActsOrGuesses() throws Exception {
        String s = strip(read(ROOT + "application/internal/PaymentEventMatchService.java"));
        // nothing but the handling columns of payment_events is ever written
        for (String line : s.split("\n")) if (line.contains("jdbc.update(")) assertThat(line.contains("UPDATE payment_events SET")).isTrue();
        assertThat(count(s, "jdbc.update(")).isEqualTo(4);
        assertThat(s.contains("INSERT") || s.contains("DELETE") || s.contains("payment_event_endpoints")).isFalse();
        // only an event still RECEIVED is changed, so a person's decision or a contradiction is never overwritten
        for (String line : s.split("\n")) if (line.contains("jdbc.update(")) assertThat(line.contains("handling = 'RECEIVED'")).isTrue();
        assertThat(count(s, "FROM payment_events WHERE handling = 'RECEIVED'")).isEqualTo(2);
        assertThat(s.contains("AND tenant_id = ? ORDER BY received_at LIMIT ?")).isTrue();
        // a failing matcher never gives a partial match
        assertThat(s.contains("catch (RuntimeException ex)")).isTrue();
        assertThat(s.contains("if (broke) {")).isTrue();
        assertThat(s.indexOf("if (broke) {") < s.indexOf("PaymentEventRules.decide(reference, owners)")).isTrue();
        assertThat(s.contains("attempts + 1 >= PaymentEventRules.MAX_MATCH_ATTEMPTS")).isTrue();
        assertThat(s.contains("PaymentEventRules.validModule(code)")).isTrue();
        assertThat(s.contains("matchers.orderedStream()")).isTrue();
        // logs carry ids and counts, never the reference
        for (String line : s.split("\n")) if (line.contains("log.")) assertThat(line.contains("reference")).isFalse();
        assertThat(s.contains("type={}\", id, ex.getClass().getSimpleName()")).isTrue();
        assertThat(s.contains("if (m.owns(tenant, provider, reference)) owners.add(code);")).isTrue();
        assertThat(s.contains("Math.max(1, Math.min(limit, PaymentEventRules.MATCH_BATCH))")).isTrue();
        for (String line : s.split("\n")) if (line.contains("log.")) assertThat(line.contains("getMessage") || line.contains("redacted")).isFalse();
        // it asks only the matcher interface: no other module is reached
        assertThat(s.contains("import za.co.handyflow.platform.events") || s.contains("import za.co.handyflow.platform.pos")).isFalse();
        String i = strip(read(ROOT + "PaymentEventMatcher.java"));
        assertThat(i.contains("boolean owns(UUID tenantId, String provider, String paymentReference);")).isTrue();
        assertThat(i.contains("String module();")).isTrue();
        assertThat(count(i, "void ")).isEqualTo(0);
    }

    @Test
    void theSweepAndTheButtonAreOffOrManagedAndTheIntakeIsUntouched() throws Exception {
        String w = strip(read(ROOT + "application/internal/PaymentEventMatchSweep.java"));
        assertThat(w.contains("if (!properties.isMatchEnabled()) return;")).isTrue();
        assertThat(w.indexOf("isMatchEnabled") < w.indexOf("matching.run(null")).isTrue();
        assertThat(count(w, "@Scheduled")).isEqualTo(1);
        assertThat(strip(read(ROOT + "config/PaymentEventProperties.java")).contains("private boolean matchEnabled = false;")).isTrue();
        assertThat(read("src/main/resources/application.yaml").contains("match-enabled: ${PAYMENT_EVENTS_MATCH_ENABLED:false}")).isTrue();
        String a = strip(read(ROOT + "application/internal/PaymentEventAdminService.java"));
        assertThat(a.contains("matching.run(tenantId.getValue(), PaymentEventRules.MATCH_BATCH)")).isTrue();
        assertThat(a.contains("audit(tenantId.getValue(), actor, \"PAYMENT_EVENTS_MATCH_RUN\", null,")).isTrue();
        String c = strip(read(ROOT + "api/PaymentEventController.java"));
        int at = c.indexOf("@PostMapping(\"/events/match\")");
        assertThat(at > 0).isTrue();
        assertThat(c.substring(at, at + 120).contains("@PreAuthorize(MANAGE)")).isTrue();
        // the intake that stores events does not match, pay or post
        String in = strip(read(ROOT + "application/internal/PaymentEventIntakeService.java"));
        assertThat(in.contains("Matcher") || in.contains("matched")).isFalse();
    }

    // ── patch 1019: Events recognises its own references ─────────────────────────────────────────────────

    @Test
    void eventsOnlyReadsAndOnlyClaimsItsOwnPaymentsForTheSameCompanyAndProvider() throws Exception {
        String m = strip(read("src/main/java/za/co/handyflow/platform/events/application/internal/EventsPaymentEventMatcher.java"));
        assertThat(m.contains("implements PaymentEventMatcher")).isTrue();
        assertThat(m.contains("MODULE = \"EVENTS\"") && m.contains("return MODULE;")).isTrue();
        // read only
        assertThat(m.contains("UPDATE ") || m.contains("INSERT ") || m.contains("DELETE ") || m.contains("jdbc.update(") || m.contains("execute(")).isFalse();
        assertThat(count(m, "jdbc.queryForObject(")).isEqualTo(1);
        // the company, the reference and the provider are all part of both lookups
        assertThat(m.contains("p.tenant_id = ? AND p.provider_ref = ? AND upper(p.provider) = upper(?)")).isTrue();
        assertThat(m.contains("r.tenant_id = ? AND r.provider_ref = ? AND p.tenant_id = r.tenant_id AND upper(p.provider) = upper(?)")).isTrue();
        assertThat(m.contains("tenantId, paymentReference, provider, tenantId, paymentReference, provider")).isTrue();
        // an empty reference, provider or company claims nothing
        assertThat(m.contains("if (tenantId == null || provider == null || provider.isBlank() || paymentReference == null || paymentReference.isBlank()) return false;")).isTrue();
        assertThat(m.contains("return Boolean.TRUE.equals(found);")).isTrue();
        // the module may use the hook and nothing else of the intake
        String pi = read("src/main/java/za/co/handyflow/platform/events/package-info.java");
        assertThat(pi.contains("allowedDependencies = {\"shared\", \"paymentevents\"}")).isTrue();
        assertThat(m.contains("import za.co.handyflow.platform.paymentevents.PaymentEventMatcher;")).isTrue();
        assertThat(count(m, "import za.co.handyflow.platform.paymentevents")).isEqualTo(1);
        String mig = strip(read("src/main/resources/db/migration/V1508__events_payment_reference_lookup.sql"));
        assertThat(count(mig, "CREATE INDEX IF NOT EXISTS")).isEqualTo(2);
        assertThat(mig.contains("ON event_payments (tenant_id, provider_ref) WHERE provider_ref IS NOT NULL")).isTrue();
        assertThat(mig.contains("ON event_refunds  (tenant_id, provider_ref) WHERE provider_ref IS NOT NULL")).isTrue();
        assertThat(mig.contains("UPDATE") || mig.contains("DELETE") || mig.contains("DROP") || mig.contains("ALTER")).isFalse();
        // the intake module still depends on nothing but shared
        assertThat(read("src/main/java/za/co/handyflow/platform/paymentevents/package-info.java").contains("allowedDependencies = {\"shared\"}")).isTrue();
    }

    // ── patch 1020: field mapping and the proposed outcome ───────────────────────────────────────────────

    private static final String LISTS_P = "COMPLETE, paid", LISTS_F = "FAILED", LISTS_R = "REFUNDED, reversed";

    private static PaymentEventRules.Proposal prop(String status, String amount, boolean cents, String state, String due) {
        return PaymentEventRules.propose(status, amount, cents, LISTS_P, LISTS_F, LISTS_R, state, due == null ? null : new java.math.BigDecimal(due));
    }

    @Test
    void aPaidNoticeForAPendingPaymentWithTheRightAmountWouldMarkItPaid() {
        PaymentEventRules.Proposal p = prop("complete", "150.00", false, "PENDING", "150.00");
        assertThat(p.kind()).isEqualTo("PAID");
        assertThat(p.text()).isEqualTo("R150.00 received, as due. Once applied, the payment would be marked paid.");
        assertThat(prop("PAID", "15000", true, "PENDING", "150.00").kind()).isEqualTo("PAID");
        assertThat(prop("paid", "150", false, "PENDING", "150.00").kind()).isEqualTo("PAID");
        assertThat(prop(" Paid ", "1,500.00".replace(",", ""), false, "PENDING", "1500.00").kind()).isEqualTo("PAID");
    }

    @Test
    void aWrongOrUnreadableAmountIsNeverProposedAsPaid() {
        PaymentEventRules.Proposal p = prop("COMPLETE", "149.99", false, "PENDING", "150.00");
        assertThat(p.kind()).isEqualTo("REVIEW");
        assertThat(p.text()).isEqualTo("The amount differs: R149.99 received, R150.00 due. The ticket would not be issued and a refund decision would be flagged.");
        assertThat(prop("COMPLETE", "150.01", false, "PENDING", "150.00").kind()).isEqualTo("REVIEW");
        assertThat(prop("COMPLETE", "150.00", false, "PENDING", null).kind()).isEqualTo("REVIEW");
        assertThat(prop("COMPLETE", null, false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop("COMPLETE", "abc", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop("COMPLETE", "-5", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop("COMPLETE", "0", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop("COMPLETE", "1e3", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
    }

    @Test
    void aRepeatALateNoticeAndAMissingPaymentAreLabelledNotActedOn() {
        assertThat(prop("COMPLETE", "150.00", false, "PAID", "150.00").kind()).isEqualTo("NONE");
        assertThat(prop("COMPLETE", "150.00", false, "REQUIRES_REFUND", "150.00").kind()).isEqualTo("NONE");
        PaymentEventRules.Proposal late = prop("COMPLETE", "150.00", false, "EXPIRED", "150.00");
        assertThat(late.kind()).isEqualTo("REVIEW");
        assertThat(late.text()).isEqualTo("The payment is expired but money arrived (R150.00). A late payment would be flagged for a refund decision.");
        assertThat(prop("COMPLETE", "150.00", false, "CANCELLED", "150.00").kind()).isEqualTo("REVIEW");
        assertThat(prop("COMPLETE", "150.00", false, null, null).kind()).isEqualTo("UNCLEAR");
    }

    @Test
    void failedNoticesOnlyChangeAPendingPaymentAndRefundsAreAlwaysLeftToAPerson() {
        assertThat(prop("FAILED", null, false, "PENDING", "150.00").kind()).isEqualTo("FAILED");
        assertThat(prop("FAILED", null, false, "PAID", "150.00").kind()).isEqualTo("NONE");
        assertThat(prop("FAILED", null, false, "PAID", "150.00").text()).isEqualTo("The payment is already paid; nothing would change.");
        for (String state : new String[]{"PENDING", "PAID", "EXPIRED", null}) {
            PaymentEventRules.Proposal r = prop("refunded", "150.00", false, state, "150.00");
            assertThat(r.kind()).isEqualTo("REFUND");
            assertThat(r.text()).isEqualTo("This is a refund or reversal. A person deals with it; HandyFlow does nothing with it on its own.");
        }
        assertThat(prop("Reversed", null, false, "PAID", "150.00").kind()).isEqualTo("REFUND");
        assertThat(prop("PENDING", "150.00", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop(null, "150.00", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
        assertThat(prop("", "150.00", false, "PENDING", "150.00").kind()).isEqualTo("UNCLEAR");
    }

    @Test
    void theMappingIsCheckedBeforeItIsSaved() {
        assertThat(PaymentEventRules.mappingProblem("data.status", "data.amount", "COMPLETE, PAID", "FAILED", "REFUNDED")).isNull();
        assertThat(PaymentEventRules.mappingProblem(null, null, null, null, null)).isNull();
        assertThat(PaymentEventRules.mappingProblem("", "", "", "", "")).isNull();
        assertThat(PaymentEventRules.mappingProblem("data..status", null, "PAID", null, null)).isEqualTo("The status field must be a JSON path like data.status.");
        assertThat(PaymentEventRules.mappingProblem("data.status", "a b", "PAID", null, null)).isEqualTo("The amount field must be a JSON path like data.amount.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, null, "FAILED", null)).isEqualTo("Say which status word means paid.");
        assertThat(PaymentEventRules.mappingProblem(null, null, "PAID", null, null)).isEqualTo("Give the status field the words belong to.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "PAID", "paid", null)).isEqualTo("The status word PAID is in more than one list.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "PAID", null, "x, X, Y, paid")).isEqualTo("The status word PAID is in more than one list.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "PAID;DROP", null, null)).isEqualTo("A status word can use letters, digits, spaces, dots, dashes and underscores, up to 40 characters.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "A".repeat(41), null, null)).isEqualTo("A status word can use letters, digits, spaces, dots, dashes and underscores, up to 40 characters.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "A1,B2,C3,D4,E5,F6,G7,H8,I9,J10,K11", null, null)).isEqualTo("Give at most 10 status words in each list.");
        assertThat(PaymentEventRules.mappingProblem("data.status", null, "A".repeat(201), null, null)).isEqualTo("Each list of status words can be at most 200 characters.");
        assertThat(PaymentEventRules.values(" Complete , paid,PAID,, ").size()).isEqualTo(2);
        assertThat(PaymentEventRules.values(null).size()).isEqualTo(0);
        assertThat(PaymentEventRules.values(" Complete , paid").get(0)).isEqualTo("COMPLETE");
        assertThat(PaymentEventRules.amount("150.50", false).toPlainString()).isEqualTo("150.50");
        assertThat(PaymentEventRules.amount("15050", true).toPlainString()).isEqualTo("150.50");
        assertThat(PaymentEventRules.amount("1234567890123", false)).isNull();
    }

    @Test
    void theProposalOnlyReadsAndTheMappingChangeIsRecordedAndStaysInTheCompany() throws Exception {
        String s = strip(read(ROOT + "application/internal/PaymentEventAdminService.java"));
        int p = s.indexOf("private PaymentEventRules.Proposal proposal(");
        int q = s.indexOf("public EndpointView setMapping(");
        assertThat(p > 0 && q > p).isTrue();
        String body = s.substring(p, q);
        assertThat(body.contains("jdbc.update(") || body.contains("INSERT") || body.contains("UPDATE ")).isFalse();
        assertThat(body.contains("if (!\"MATCHED\".equals(e.handling()) || e.matchedModule() == null || e.paymentReference() == null || d.redactedBody() == null) return null;")).isTrue();
        assertThat(body.contains("WHERE id = ? AND tenant_id = ?")).isTrue();
        assertThat(body.contains("if (!e.matchedModule().equals(mt.module())) continue;")).isTrue();
        assertThat(body.contains("catch (RuntimeException ex)")).isTrue();
        assertThat(body.contains("PaymentEventRules.propose(status, amount, m.amountInCents(), m.paidValues(), m.failedValues(), m.refundValues(), x == null ? null : x.state(), x == null ? null : x.amountDue())")).isTrue();
        for (String line : body.split("\n")) if (line.contains("log.")) assertThat(line.contains("getMessage") || line.contains("redactedBody") || line.contains("status") && !line.contains("event={}")).isFalse();
        String set = s.substring(q);
        assertThat(set.contains("need(actor);")).isTrue();
        assertThat(set.contains("if (\"REVOKED\".equals(e.status()))")).isTrue();
        assertThat(set.contains("PaymentEventRules.mappingProblem(m.statusPath(), m.amountPath(), m.paidValues(), m.failedValues(), m.refundValues())")).isTrue();
        assertThat(set.contains("WHERE id = ? AND tenant_id = ? AND status <> 'REVOKED'")).isTrue();
        assertThat(set.contains("audit(t, actor, \"PAYMENT_ENDPOINT_MAPPING_CHANGED\", id, \"{}\");")).isTrue();
        // the audit detail is empty: no field names or status words are copied into it
        assertThat(set.contains("audit(t, actor, \"PAYMENT_ENDPOINT_MAPPING_CHANGED\", id, \"{}\")")).isTrue();
        // reading is limited to the company's own endpoint
        assertThat(s.contains("ORDER BY status, created_at DESC")).isTrue();
        String c = strip(read(ROOT + "api/PaymentEventController.java"));
        int at = c.indexOf("@PutMapping(\"/endpoints/{id}/mapping\")");
        assertThat(at > 0).isTrue();
        assertThat(c.substring(at, at + 90).contains("@PreAuthorize(MANAGE)")).isTrue();
        assertThat(c.contains("Boolean.TRUE.equals(b.amountInCents())")).isTrue();
        // the owning module only describes: the interface default says nothing, Events reads only
        String i = strip(read(ROOT + "PaymentEventMatcher.java"));
        assertThat(i.contains("default Optional<Expectation> expectation(UUID tenantId, String provider, String paymentReference) { return Optional.empty(); }")).isTrue();
        String ev = strip(read("src/main/java/za/co/handyflow/platform/events/application/internal/EventsPaymentEventMatcher.java"));
        int ex = ev.indexOf("public Optional<Expectation> expectation(");
        assertThat(ex > 0).isTrue();
        String exb = ev.substring(ex);
        assertThat(exb.contains("SELECT status, amount FROM event_payments WHERE tenant_id = ? AND provider_ref = ? AND upper(provider) = upper(?) ORDER BY created_at DESC LIMIT 1")).isTrue();
        assertThat(exb.contains("jdbc.update(") || exb.contains("INSERT") || exb.contains("UPDATE ") || exb.contains("DELETE")).isFalse();
        assertThat(exb.contains("tenantId, paymentReference, provider);")).isTrue();
    }

    @Test
    void theMappingMigrationOnlyAddsColumns() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1509__payment_event_field_mapping.sql"));
        assertThat(count(m, "ADD COLUMN IF NOT EXISTS")).isEqualTo(6);
        assertThat(m.contains("amount_in_cents  BOOLEAN NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(m.contains("UPDATE") || m.contains("DELETE") || m.contains("DROP") || m.contains("TRIGGER")).isFalse();
        // the intake that stores events never reads the mapping
        assertThat(strip(read(ROOT + "application/internal/PaymentEventIntakeService.java")).contains("status_path")).isFalse();
        assertThat(strip(read(ROOT + "application/internal/PaymentEventMatchService.java")).contains("status_path")).isFalse();
    }

    // ── patch 1021: clearing old stored bodies ───────────────────────────────────────────────────────────

    @Test
    void theNumberOfDaysIsCheckedAndTheCutoffIsCountedBack() {
        assertThat(PaymentEventRules.retentionProblem(365)).isNull();
        assertThat(PaymentEventRules.retentionProblem(30)).isNull();
        assertThat(PaymentEventRules.retentionProblem(3650)).isNull();
        assertThat(PaymentEventRules.retentionProblem(29)).isEqualTo("Keep stored bodies for at least 30 days.");
        assertThat(PaymentEventRules.retentionProblem(0)).isEqualTo("Keep stored bodies for at least 30 days.");
        assertThat(PaymentEventRules.retentionProblem(-5)).isEqualTo("Keep stored bodies for at least 30 days.");
        assertThat(PaymentEventRules.retentionProblem(3651)).isEqualTo("Keep stored bodies for at most 3650 days.");
        java.time.Instant now = java.time.Instant.parse("2027-12-26T00:00:00Z");
        assertThat(PaymentEventRules.retentionCutoff(now, 365).toString()).isEqualTo("2026-12-26T00:00:00Z");
        assertThat(PaymentEventRules.RETENTION_BATCH).isEqualTo(500);
    }

    @Test
    void theClearingIsOffByDefaultCleansOnlyClosedEventsAndOnlyTheBody() throws Exception {
        String props = strip(read(ROOT + "config/PaymentEventProperties.java"));
        assertThat(props.contains("private boolean retentionEnabled = false;")).isTrue();
        assertThat(props.contains("private int retentionDays = 365;")).isTrue();
        String y = read("src/main/resources/application.yaml");
        assertThat(y.contains("retention-enabled: ${PAYMENT_EVENTS_RETENTION_ENABLED:false}")).isTrue();
        assertThat(y.contains("retention-days: ${PAYMENT_EVENTS_RETENTION_DAYS:365}")).isTrue();
        String r = strip(read(ROOT + "application/internal/PaymentEventRetentionService.java"));
        assertThat(r.contains("if (!properties.isRetentionEnabled()) return;")).isTrue();
        assertThat(r.indexOf("isRetentionEnabled") < r.indexOf("clearOld(Instant.now())")).isTrue();
        assertThat(r.contains("String problem = PaymentEventRules.retentionProblem(properties.getRetentionDays());")).isTrue();
        assertThat(r.contains("if (problem != null) {") && r.contains("return 0; }")).isTrue();
        assertThat(count(r, "jdbc.update(")).isEqualTo(1);
        assertThat(r.contains("UPDATE payment_events SET redacted_body = NULL, body_cleared_at = ? WHERE id IN (")).isTrue();
        assertThat(r.contains("WHERE redacted_body IS NOT NULL AND handling IN ('DONE', 'IGNORED') AND handled_at IS NOT NULL AND handled_at < ? ")).isTrue();
        assertThat(r.contains("ORDER BY handled_at LIMIT ?)")).isTrue();
        assertThat(r.contains("DELETE") || r.contains("TRUNCATE") || r.contains("body_sha256")).isFalse();
        assertThat(r.contains("PaymentEventRules.retentionCutoff(now, properties.getRetentionDays())")).isTrue();
        assertThat(r.contains("Timestamp.from(now), Timestamp.from(cutoff), PaymentEventRules.RETENTION_BATCH")).isTrue();
        assertThat(r.contains("PaymentEventRules.RETENTION_BATCH")).isTrue();
        assertThat(r.contains("@Scheduled(cron = \"0 30 3 * * *\", zone = \"Africa/Johannesburg\")")).isTrue();
        for (String line : r.split("\n")) if (line.contains("log.")) assertThat(line.contains("redacted") || line.contains("reference") || line.contains("getMessage")).isFalse();
    }

    @Test
    void theMigrationAllowsExactlyOneChangeToTheBody() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1510__payment_event_body_retention.sql"));
        assertThat(m.contains("ALTER COLUMN redacted_body DROP NOT NULL")).isTrue();
        assertThat(m.contains("ADD COLUMN IF NOT EXISTS body_cleared_at TIMESTAMPTZ")).isTrue();
        assertThat(m.contains("CHECK ((redacted_body IS NOT NULL AND body_cleared_at IS NULL) OR (redacted_body IS NULL AND body_cleared_at IS NOT NULL))")).isTrue();
        assertThat(m.contains("IF NOT (OLD.redacted_body IS NOT NULL AND NEW.redacted_body IS NULL AND OLD.body_cleared_at IS NULL AND NEW.body_cleared_at IS NOT NULL")).isTrue();
        assertThat(m.contains("AND OLD.handling IN ('DONE', 'IGNORED') AND NEW.handling = OLD.handling) THEN")).isTrue();
        assertThat(m.contains("NEW.body_sha256 IS DISTINCT FROM OLD.body_sha256")).isTrue();
        assertThat(m.contains("NEW.payment_reference IS DISTINCT FROM OLD.payment_reference")).isTrue();
        assertThat(m.contains("A received payment event cannot be deleted.")).isTrue();
        assertThat(count(m, "RAISE EXCEPTION")).isEqualTo(3);
        assertThat(m.contains("DELETE FROM") || m.contains("DROP TABLE") || m.contains("DROP TRIGGER")).isFalse();
        String a = strip(read(ROOT + "application/internal/PaymentEventAdminService.java"));
        assertThat(a.contains("matched_module, match_note, body_cleared_at")).isTrue();
        assertThat(a.contains("ts(rs.getTimestamp(\"body_cleared_at\"))")).isTrue();
    }
}
