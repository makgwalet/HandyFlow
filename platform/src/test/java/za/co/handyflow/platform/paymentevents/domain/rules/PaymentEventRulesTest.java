package za.co.handyflow.platform.paymentevents.domain.rules;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Payment event intake, part 1 (1013): the rules, the migration and the wiring of the service. */
class PaymentEventRulesTest {

    private static final String SECRET = "hfps_exampleexampleexampleexample";
    private static final long NOW = 1_800_000_000L;
    private static String read(String p) throws Exception { return Files.readString(Path.of(p)); }
    private static String strip(String s) { return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("--[^\n]*", "").replaceAll("//[^\n]*", ""); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static PaymentEventRules.Check v(String scheme, String sig, String ts, String body) { return PaymentEventRules.verify(scheme, SECRET, sig, ts, body, NOW); }

    @Test
    void aBodySignatureIsAcceptedOnlyWhenItMatches() {
        String body = "{\"id\":\"evt_1\"}";
        String sig = PaymentEventRules.sign(SECRET, body);
        assertThat(v(PaymentEventRules.BODY, sig, null, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(v(PaymentEventRules.BODY, "sha256=" + sig, null, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(v(PaymentEventRules.BODY, "  " + sig.toUpperCase() + " ", null, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(v(PaymentEventRules.BODY, sig, null, body + " ")).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, sig.substring(0, 60), null, body)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, sig + "0", null, body)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, sig.substring(1), null, body)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(PaymentEventRules.verify(PaymentEventRules.BODY, SECRET + "x", sig, null, body, NOW)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, null, null, body)).isEqualTo(PaymentEventRules.Check.NO_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, "  ", null, body)).isEqualTo(PaymentEventRules.Check.NO_SIGNATURE);
        assertThat(v(PaymentEventRules.BODY, sig, null, null)).isEqualTo(PaymentEventRules.Check.TOO_LARGE);
        assertThat(v(PaymentEventRules.BODY, sig, null, "x".repeat(PaymentEventRules.MAX_BODY_CHARS + 1))).isEqualTo(PaymentEventRules.Check.TOO_LARGE);
    }

    @Test
    void aTimestampedSignatureNeedsAFreshTimeCoveredBySignature() {
        String body = "{\"id\":\"evt_1\"}";
        String ts = String.valueOf(NOW - 100);
        String sig = PaymentEventRules.sign(SECRET, ts + "." + body);
        assertThat(v(PaymentEventRules.TIMESTAMPED, sig, ts, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, body), ts, body)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.TIMESTAMPED, sig, String.valueOf(NOW - 99), body)).isEqualTo(PaymentEventRules.Check.BAD_SIGNATURE);
        assertThat(v(PaymentEventRules.TIMESTAMPED, sig, null, body)).isEqualTo(PaymentEventRules.Check.NO_TIMESTAMP);
        assertThat(v(PaymentEventRules.TIMESTAMPED, sig, "soon", body)).isEqualTo(PaymentEventRules.Check.NO_TIMESTAMP);
        String old = String.valueOf(NOW - 301), edge = String.valueOf(NOW - 300), ahead = String.valueOf(NOW + 301), early = String.valueOf(NOW + 300);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, old + "." + body), old, body)).isEqualTo(PaymentEventRules.Check.STALE_TIMESTAMP);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, edge + "." + body), edge, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, ahead + "." + body), ahead, body)).isEqualTo(PaymentEventRules.Check.STALE_TIMESTAMP);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, early + "." + body), early, body)).isEqualTo(PaymentEventRules.Check.OK);
        String ms = String.valueOf(NOW * 1000);
        assertThat(v(PaymentEventRules.TIMESTAMPED, PaymentEventRules.sign(SECRET, ms + "." + body), ms, body)).isEqualTo(PaymentEventRules.Check.OK);
        assertThat(PaymentEventRules.epochSeconds(ms) == NOW).isTrue();
        assertThat(PaymentEventRules.epochSeconds("12a")).isNull();
        assertThat(PaymentEventRules.epochSeconds(null)).isNull();
    }

    @Test
    void theKnownHmacValueIsPinned() {
        // RFC 4231 test case 2
        assertThat(PaymentEventRules.sign("Jefe", "what do ya want for nothing?")).isEqualTo("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
        assertThat(PaymentEventRules.sha256Hex("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void redactionMasksCardLikeNumbersAndSecretFieldsButKeepsTheRest() {
        String r = PaymentEventRules.redact("{\"id\":\"evt_1\",\"amount\":12550,\"note\":\"card 4111 1111 1111 1111 paid\",\"created\":1800000000000,"
                + "\"card_number\":\"4111111111111111\",\"CVV\":123,\"payer\":{\"id_number\":\"8001015009087\",\"name\":\"A\"},\"api_token\":\"abc\"}");
        assertThat(r.contains("4111")).isFalse();
        assertThat(r.contains("8001015009087")).isFalse();
        assertThat(r.contains("\"CVV\":\"[masked]\"")).isTrue();
        assertThat(r.contains("\"api_token\":\"[masked]\"")).isTrue();
        assertThat(r.contains("card [masked] paid")).isTrue();
        assertThat(r.contains("\"amount\":12550")).isTrue();
        assertThat(r.contains("\"created\":1800000000000")).isTrue();
        assertThat(r.contains("\"id\":\"evt_1\"")).isTrue();
        assertThat(r.contains("\"name\":\"A\"")).isTrue();
        assertThat(PaymentEventRules.redact("ref 123456789012")).isEqualTo("ref 123456789012");
        assertThat(PaymentEventRules.redact("ref 1234567890123")).isEqualTo("ref [masked]");
        assertThat(PaymentEventRules.redact(null)).isEqualTo("");
    }

    @Test
    void aRepeatIsARetryOrAContradiction() {
        assertThat(PaymentEventRules.repeat("aa", "aa")).isEqualTo(PaymentEventRules.Repeat.DUPLICATE);
        assertThat(PaymentEventRules.repeat("aa", "bb")).isEqualTo(PaymentEventRules.Repeat.CONTRADICTORY);
    }

    @Test
    void namesAndIdsAreChecked() {
        String good = "hfpe_" + "a".repeat(32);
        assertThat(PaymentEventRules.validToken(good)).isTrue();
        assertThat(PaymentEventRules.validToken(good + "a")).isFalse();
        assertThat(PaymentEventRules.validToken("hfpe_" + "a".repeat(31))).isFalse();
        assertThat(PaymentEventRules.validToken("hfpx_" + "a".repeat(32))).isFalse();
        assertThat(PaymentEventRules.validToken("hfpe_" + "a".repeat(31) + "!")).isFalse();
        assertThat(PaymentEventRules.validToken(null)).isFalse();
        assertThat(PaymentEventRules.validHeaderName("X-Signature")).isTrue();
        assertThat(PaymentEventRules.validHeaderName("X Sig")).isFalse();
        assertThat(PaymentEventRules.validHeaderName("1abc")).isFalse();
        assertThat(PaymentEventRules.validPath("data.object.id")).isTrue();
        assertThat(PaymentEventRules.validPath("data..id")).isFalse();
        assertThat(PaymentEventRules.validPath("a.b.c.d.e.f.g")).isFalse();
        assertThat(PaymentEventRules.validPath("data[0]")).isFalse();
        assertThat(PaymentEventRules.validProvider("PAYFAST")).isTrue();
        assertThat(PaymentEventRules.validProvider("payfast")).isFalse();
        assertThat(PaymentEventRules.validEventId("evt_1:a-b.c")).isTrue();
        assertThat(PaymentEventRules.validEventId("evt 1")).isFalse();
        assertThat(PaymentEventRules.validEventId("x".repeat(101))).isFalse();
        assertThat(PaymentEventRules.validEventId("")).isFalse();
        assertThat(PaymentEventRules.validReference("INV 0042/A")).isTrue();
        assertThat(PaymentEventRules.validReference("  ")).isFalse();
        assertThat(PaymentEventRules.validReference("a;b")).isFalse();
    }

    @Test
    void theMigrationKeepsTheBodyFixedAndEventIdsUnique() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1504__payment_event_intake.sql"));
        assertThat(m.contains("CONSTRAINT uq_payment_event UNIQUE (tenant_id, provider, provider_event_id)")).isTrue();
        assertThat(m.contains("CREATE UNIQUE INDEX IF NOT EXISTS uq_pee_token_hash ON payment_event_endpoints (token_hash)")).isTrue();
        assertThat(m.contains("secret_enc       TEXT         NOT NULL")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON payment_events FOR EACH ROW EXECUTE FUNCTION payment_events_guard()")).isTrue();
        assertThat(m.contains("CHECK (scheme IN ('HMAC_SHA256_BODY', 'HMAC_SHA256_TIMESTAMPED'))")).isTrue();
        for (String col : new String[]{"NEW.id", "NEW.tenant_id", "NEW.endpoint_id", "NEW.provider ", "NEW.provider_event_id", "NEW.event_type", "NEW.payment_reference", "NEW.body_sha256", "NEW.redacted_body", "NEW.received_at"})
            assertThat(m.contains(col.trim() + " IS DISTINCT FROM OLD." + col.substring(4).trim())).isTrue();
        assertThat(m.contains("RAISE EXCEPTION 'A received payment event cannot be deleted.'")).isTrue();
        assertThat(m.contains("CHECK (handling IN ('RECEIVED', 'UNMATCHED', 'FAILED', 'CONTRADICTORY', 'DONE', 'IGNORED'))")).isTrue();
        assertThat(m.contains("scheme <> 'HMAC_SHA256_TIMESTAMPED' OR timestamp_header IS NOT NULL")).isTrue();
        assertThat(m.toLowerCase().contains("secret ") && !m.contains("secret_enc")).isFalse();
        assertThat(m.contains("token CHAR") || m.contains("token VARCHAR")).isFalse();
    }

    @Test
    void theServiceProvesBeforeItKeepsAndNeverActs() throws Exception {
        String s = strip(read("src/main/java/za/co/handyflow/platform/paymentevents/application/internal/PaymentEventIntakeService.java"));
        int verify = s.indexOf("PaymentEventRules.verify("), insert = s.indexOf("INSERT INTO payment_events"), parse = s.indexOf("JSON.readTree");
        assertThat(verify > 0 && verify < parse && parse < insert).isTrue();
        assertThat(s.contains("WHERE token_hash = ? AND status = 'ACTIVE'") && s.contains("PaymentEventRules.sha256Hex(token)")).isTrue();
        assertThat(s.contains("encryption.decrypt(e.secretEnc())")).isTrue();
        assertThat(s.contains("PaymentEventRules.redact(rawBody)")).isTrue();
        assertThat(s.contains("ON CONFLICT (tenant_id, provider, provider_event_id) DO NOTHING")).isTrue();
        assertThat(s.contains("handling = 'CONTRADICTORY', conflict_count = conflict_count + 1")).isTrue();
        assertThat(s.contains("PaymentEventRules.repeat(")).isTrue();
        assertThat(s.contains("rejected_count = rejected_count + 1")).isTrue();
        assertThat(count(s, "rejected_count = rejected_count + 1")).isEqualTo(2);
        assertThat(s.contains("check != PaymentEventRules.Check.OK")).isTrue();
        assertThat(s.contains("e.tenantId(), e.id(), e.provider(), eventId")).isTrue();
        // never logs the body, the secret or the token
        for (String line : s.split("\n")) if (line.contains("log.")) assertThat(line.contains("rawBody") || line.contains("token") || line.contains("secret") || line.contains("headers")).isFalse();
        // part 1 acts on nothing
        assertThat(s.contains("UPDATE payments") || s.contains("INSERT INTO journal") || s.contains("ledger")).isFalse();
        assertThat(s.contains("@Transactional\n    public Received receive")).isTrue();
        assertThat(s.contains("@Transactional(readOnly")).isFalse();
    }

    @Test
    void thePublicReceiverIsOffByDefaultAndOnlyStoresAndChecks() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/";
        String props = strip(read(base + "paymentevents/config/PaymentEventProperties.java"));
        assertThat(props.contains("private boolean publicEnabled = false;")).isTrue();
        assertThat(props.contains("prefix = \"handyflow.payment-events\"")).isTrue();
        assertThat(read("src/main/resources/application.yaml").contains("public-enabled: ${PAYMENT_EVENTS_PUBLIC_ENABLED:false}")).isTrue();

        String c = strip(read(base + "paymentevents/api/PaymentEventPublicController.java"));
        assertThat(c.contains("@RequestMapping(\"/api/v1/public/payment-events\")")).isTrue();
        assertThat(count(c, "@PostMapping")).isEqualTo(1);
        assertThat(count(c, "@GetMapping") + count(c, "@PutMapping") + count(c, "@DeleteMapping") + count(c, "@PatchMapping")).isEqualTo(0);
        assertThat(count(c, "PreAuthorize")).isEqualTo(0);
        assertThat(count(c, "TenantContext")).isEqualTo(0);
        // switched off: answered before anything is read or stored
        int off = c.indexOf("if (!properties.isPublicEnabled()) return ResponseEntity.notFound().build();");
        assertThat(off > 0).isTrue();
        assertThat(off < c.indexOf("intake.receive(")).isTrue();
        assertThat(c.indexOf("body.length > PaymentEventRules.MAX_BODY_CHARS") > off).isTrue();
        assertThat(c.contains("ResponseEntity.status(413)")).isTrue();
        // the exact bytes are signed: read as bytes, decoded as UTF-8 once
        assertThat(c.contains("@RequestBody(required = false) byte[] body")).isTrue();
        assertThat(c.contains("new String(body, StandardCharsets.UTF_8)")).isTrue();
        // every answer is empty, and refused calls are not told why
        assertThat(c.contains("case STORED, DUPLICATE, CONTRADICTORY -> ResponseEntity.ok().build();")).isTrue();
        assertThat(c.contains("case REJECTED -> ResponseEntity.status(401).build();")).isTrue();
        assertThat(c.contains("case UNREADABLE -> ResponseEntity.badRequest().build();")).isTrue();
        assertThat(c.contains("case UNKNOWN_ENDPOINT -> ResponseEntity.notFound().build();")).isTrue();
        assertThat(count(c, ".body(")).isEqualTo(0);
        // it never touches matching, payment or posting
        assertThat(c.contains("Accounting") || c.contains("Payment(") || c.contains("jdbc")).isFalse();

        String sec = read(base + "config/SecurityConfig.java");
        assertThat(count(sec, "\"/api/v1/public/payment-events/**\"")).isEqualTo(1);
        assertThat(sec.contains("/api/v1/platform/payment-events")).isFalse();
        assertThat(read(base + "config/RateLimitFilter.java").contains("^/api/v1/public/payment-events/[^/]+$\"), 600, 10 * 60 * 1_000L)")).isTrue();
        assertThat(read(base + "paymentevents/package-info.java").contains("allowedDependencies = {\"shared\"}")).isTrue();
    }
}
