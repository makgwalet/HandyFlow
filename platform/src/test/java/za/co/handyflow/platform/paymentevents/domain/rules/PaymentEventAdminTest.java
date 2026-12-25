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
        assertThat(s.contains("UPDATE payment_event_endpoints SET secret_enc = ? WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'")).isTrue();
        assertThat(s.contains("new Created(one(t, id), null, secret)")).isTrue();
        for (String line : s.split("\n")) if (line.contains("log.") || line.contains("audit(")) assertThat(line.contains("token") || line.contains("secret(") || line.contains("Secret()") || line.contains("redacted")).isFalse();
        for (String line : s.split("\n")) if ((line.contains("FROM payment_event") || line.contains("UPDATE payment_event")) && !line.contains("INSERT")) assertThat(line.contains("tenant_id = ?")).isTrue();
        assertThat(s.contains("PAYMENT_ENDPOINT_CREATED") && s.contains("PAYMENT_ENDPOINT_SECRET_ROTATED") && s.contains("PAYMENT_ENDPOINT_REVOKED") && s.contains("PAYMENT_EVENT_CLOSED")).isTrue();
        assertThat(count(s, "need(actor)")).isEqualTo(4);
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
        int mappings = count(c, "@GetMapping(") + count(c, "@PostMapping(");
        assertThat(mappings).isEqualTo(7);
        assertThat(count(c, "@PreAuthorize(MANAGE)")).isEqualTo(7);
        assertThat(c.contains("@RequestMapping(\"/api/v1/platform/payment-events\")")).isTrue();
        assertThat(c.contains("\"Cache-Control\", \"no-store\"")).isTrue();
        assertThat(count(c, "return noStore(")).isEqualTo(7);
        assertThat(count(c, "TenantContext.getCurrentUserId()")).isEqualTo(4);
        assertThat(count(c, "TenantContext.getTenantIdAsObject()")).isEqualTo(7);
        assertThat(c.contains("@DeleteMapping") || c.contains("@PutMapping")).isFalse();
    }

    @Test
    void stillNothingPublic() throws Exception {
        String sec = read("src/main/java/za/co/handyflow/platform/config/SecurityConfig.java");
        assertThat(sec.contains("payment-events") || sec.contains("paymentevents")).isFalse();
        assertThat(Files.exists(Path.of(ROOT + "api/PaymentEventPublicController.java"))).isFalse();
    }
}
