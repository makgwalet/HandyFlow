package za.co.handyflow.platform.paymentevents.domain.rules;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Applying a matched payment notification (patch 1024): the rules, the migration and the wiring, checked by source text where Spring cannot run. */
class PaymentEventApplyTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/";
    private static String read(String p) throws Exception { return Files.readString(Path.of(p)); }
    private static String strip(String s) { return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("--[^\n]*", "").replaceAll("(?m)^\\s*//.*$", ""); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }

    @Test void onlyAMatchedOpenEventThatWouldMarkPaidCanBeApplied() {
        assertThat(PaymentEventRules.applyProblem("MATCHED", "EVENTS", "PAID", true)).isNull();
        assertThat(PaymentEventRules.applyProblem("RECEIVED", "EVENTS", "PAID", true) != null).isTrue();
        assertThat(PaymentEventRules.applyProblem("UNMATCHED", "EVENTS", "PAID", true) != null).isTrue();
        assertThat(PaymentEventRules.applyProblem("DONE", "EVENTS", "PAID", true) != null).isTrue();
        assertThat(PaymentEventRules.applyProblem("IGNORED", "EVENTS", "PAID", true) != null).isTrue();
        assertThat(PaymentEventRules.applyProblem(null, "EVENTS", "PAID", true) != null).isTrue();
        assertThat(PaymentEventRules.applyProblem("MATCHED", null, "PAID", true)).isEqualTo("No module has claimed this payment.");
        assertThat(PaymentEventRules.applyProblem("MATCHED", " ", "PAID", true)).isEqualTo("No module has claimed this payment.");
        assertThat(PaymentEventRules.applyProblem("MATCHED", "EVENTS", "PAID", false)).isEqualTo("The stored notification was cleared, so it can no longer be applied.");
        for (String kind : new String[] {"REFUND", "FAILED", "REVIEW", "NONE", "UNCLEAR", null})
            assertThat(PaymentEventRules.applyProblem("MATCHED", "EVENTS", kind, true)).isEqualTo("Only a notification that would mark a waiting payment as paid can be applied. Refunds, reversals and anything unclear stay with a person.");
    }

    @Test void theProposalCarriesTheAmountOnlyWhenItWouldMarkPaid() {
        PaymentEventRules.Proposal ok = PaymentEventRules.propose("paid", "150.00", false, "PAID", "FAILED", "REFUNDED", "PENDING", new java.math.BigDecimal("150.00"));
        assertThat(ok.kind()).isEqualTo("PAID");
        assertThat(ok.amount().toPlainString()).isEqualTo("150.00");
        assertThat(PaymentEventRules.propose("PAID", "150", false, "PAID", "FAILED", "REFUNDED", "PENDING", new java.math.BigDecimal("150.0")).amount().toPlainString()).isEqualTo("150.00");
        PaymentEventRules.Proposal cents = PaymentEventRules.propose("PAID", "15000", true, "PAID", "FAILED", "REFUNDED", "PENDING", new java.math.BigDecimal("150.00"));
        assertThat(cents.amount().compareTo(new java.math.BigDecimal("150")) == 0).isTrue();
        PaymentEventRules.Proposal other = PaymentEventRules.propose("PAID", "149.00", false, "PAID", "FAILED", "REFUNDED", "PENDING", new java.math.BigDecimal("150.00"));
        assertThat(other.kind()).isEqualTo("REVIEW");
        assertThat(other.amount()).isNull();
        assertThat(PaymentEventRules.propose("REFUNDED", "150", false, "PAID", "FAILED", "REFUNDED", "PAID", new java.math.BigDecimal("150")).amount()).isNull();
        assertThat(PaymentEventRules.propose("PAID", "150", false, "PAID", "FAILED", "REFUNDED", "PAID", new java.math.BigDecimal("150")).kind()).isEqualTo("NONE");
    }

    @Test void theServiceAsksTheProviderOutsideAnyTransactionAndChecksAgainUnderTheLock() throws Exception {
        String s = strip(read(ROOT + "paymentevents/application/internal/PaymentEventApplyService.java"));
        int off = s.indexOf("if (!properties.isApplyEnabled())");
        int plan = s.indexOf("tx.execute(s -> plan(tenantId, id))");
        int find = s.indexOf("verifiers.orderedStream()");
        int ask = s.indexOf("verifier.confirmsPaid(t, plan.reference(), plan.amount())");
        int notConfirmed = s.indexOf("if (!confirmed) throw");
        int locked = s.indexOf("tx.execute(s -> applyLocked(tenantId, id, actor, plan))");
        assertThat(off > 0 && off < plan && plan < find && find < ask && ask < notConfirmed && notConfirmed < locked).isTrue();
        // the provider is asked outside both transactions: the whole apply method is not transactional
        int applyAt = s.indexOf("public Applied apply(");
        assertThat(s.substring(Math.max(0, applyAt - 40), applyAt).contains("@Transactional")).isFalse();
        assertThat(s.contains("Transactional")).isFalse();
        assertThat(s.contains(".orElseThrow(() -> new HandyFlowException(\"There is no provider check for")).isTrue();
        assertThat(s.contains("filter(v -> plan.provider().equalsIgnoreCase(v.provider()))")).isTrue();
        assertThat(s.indexOf("if (actor == null) throw new AccessDeniedException(") > 0 && s.indexOf("if (actor == null) throw new AccessDeniedException(") < off).isTrue();
        assertThat(s.contains("PAYMENT_EVENT_NO_PROVIDER_CHECK") && s.contains("PAYMENT_EVENT_NOT_CONFIRMED") && s.contains("PAYMENT_EVENT_PROVIDER_CHECK_FAILED") && s.contains("PAYMENT_EVENT_APPLY_OFF")).isTrue();
        assertThat(s.contains("HttpStatus.BAD_GATEWAY")).isTrue();
        // under the lock
        int lock = s.indexOf("SELECT handling FROM payment_events WHERE id = ? AND tenant_id = ? FOR UPDATE");
        int again = s.indexOf("Plan now = plan(tenantId, id)");
        int apply = s.indexOf("module.applyPaid(t, now.provider(), now.reference(), \"pe:\" + id, now.amount(), now.bodySha256())");
        int close = s.indexOf("UPDATE payment_events SET handling = 'DONE'");
        int audit = s.indexOf("'PAYMENT_EVENT_APPLIED'");
        assertThat(lock > 0 && lock < again && again < apply && apply < close && close < audit).isTrue();
        assertThat(s.contains("WHERE id = ? AND tenant_id = ? AND handling = 'MATCHED'\"")).isTrue();
        assertThat(s.contains("if (n != 1) throw")).isTrue();
        assertThat(s.contains("before.amount().compareTo(now.amount()) != 0")).isTrue();
        assertThat(s.contains("PaymentEventRules.applyProblem(e.handling(), e.matchedModule(), p == null ? null : p.kind(), d.redactedBody() != null)")).isTrue();
        // no secrets, references or amounts in the log or the audit entry
        for (String line : s.split("\\n")) if (line.contains("log.")) assertThat(line.contains("reference") || line.contains("amount") || line.contains("Body")).isFalse();
        assertThat(s.contains("{\\\"module\\\":\\\"\" + now.module() + \"\\\",\\\"outcome\\\":\\\"\" + outcome + \"\\\"}")).isTrue();
        assertThat(s.contains("The provider could not be asked just now")).isTrue();
        assertThat(s.contains("ex.getMessage()")).isFalse();
    }

    @Test void theEndpointNeedsItsOwnRightAndTheSwitchIsOffByDefault() throws Exception {
        String c = strip(read(ROOT + "paymentevents/api/PaymentEventController.java"));
        int i = c.indexOf("@PostMapping(\"/events/{id}/apply\")");
        assertThat(i > 0 && c.substring(i, i + 80).contains("@PreAuthorize(APPLY)")).isTrue();
        assertThat(c.contains("private static final String APPLY = \"hasAuthority('PAYMENT_EVENTS_APPLY')\"")).isTrue();
        assertThat(c.contains("applyService.apply(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())")).isTrue();
        assertThat(strip(read(ROOT + "paymentevents/config/PaymentEventProperties.java")).contains("private boolean applyEnabled = false;")).isTrue();
        assertThat(read("src/main/resources/application.yaml").contains("apply-enabled: ${PAYMENT_EVENTS_APPLY_ENABLED:false}")).isTrue();
    }

    @Test void noProviderCheckExistsYetSoNothingCanBeApplied() throws Exception {
        String v = strip(read(ROOT + "paymentevents/PaymentEventVerifier.java"));
        assertThat(v.contains("interface PaymentEventVerifier") && v.contains("boolean confirmsPaid(UUID tenantId, String paymentReference, BigDecimal amount)")).isTrue();
        try (var w = java.nio.file.Files.walk(Path.of("src/main/java"))) {
            long implementers = w.filter(p -> p.toString().endsWith(".java")).filter(p -> { try { return strip(Files.readString(p)).matches("(?s).*implements[^{]*PaymentEventVerifier.*"); } catch (Exception e) { return false; } }).count();
            assertThat(implementers == 0).isTrue();
        }
    }

    @Test void eventsAppliesThroughItsOwnLedgerAndLeavesAnythingElseOpen() throws Exception {
        String m = strip(read(ROOT + "events/application/internal/EventsPaymentEventMatcher.java"));
        assertThat(m.contains("private final PaymentLedgerService ledger;")).isTrue();
        assertThat(m.contains("new PaymentGateway.PaymentNotification(eventKey, ids.get(0), PaymentGateway.Outcome.PAID, amountReceived, null), bodySha256")).isTrue();
        assertThat(m.contains("if (ids.isEmpty()) return Optional.empty();")).isTrue();
        assertThat(m.contains("case APPLIED_PAID, REINSTATED, REQUIRES_REFUND -> Optional.of(new PaidResult(o.name()));")).isTrue();
        assertThat(m.contains("default -> Optional.empty();")).isTrue();
        assertThat(m.contains("WHERE tenant_id = ? AND provider_ref = ? AND upper(provider) = upper(?) ORDER BY created_at DESC LIMIT 1\",\n                (rs, i) -> rs.getObject(1, UUID.class)")).isTrue();
        assertThat(m.contains("Outcome.FAILED") || m.contains("REFUND\u0000")).isFalse();
        String spi = strip(read(ROOT + "paymentevents/PaymentEventMatcher.java"));
        int d = spi.indexOf("default Optional<PaidResult> applyPaid(");
        assertThat(d > 0 && spi.substring(d, spi.indexOf("\n", d)).endsWith("{ return Optional.empty(); }")).isTrue();
    }

    @Test void theMigrationRecordsWhoAppliedAndNeverLetsItChange() throws Exception {
        String m = strip(read("src/main/resources/db/migration/V1512__payment_event_apply.sql"));
        assertThat(m.contains("ADD COLUMN IF NOT EXISTS applied_by UUID") && m.contains("ADD COLUMN IF NOT EXISTS applied_at TIMESTAMPTZ") && m.contains("ADD COLUMN IF NOT EXISTS apply_outcome VARCHAR(40)")).isTrue();
        assertThat(m.contains("applied_by IS NOT NULL AND applied_at IS NOT NULL AND apply_outcome IS NOT NULL AND handling = 'DONE' AND matched_module IS NOT NULL")).isTrue();
        assertThat(m.contains("RAISE EXCEPTION 'An applied payment event cannot be changed.'")).isTrue();
        assertThat(m.contains("OR NEW.apply_outcome IS DISTINCT FROM OLD.apply_outcome) THEN")).isTrue();
        assertThat(m.contains("IF OLD.applied_at IS NOT NULL AND (NEW.applied_by IS DISTINCT FROM OLD.applied_by OR NEW.applied_at IS DISTINCT FROM OLD.applied_at")).isTrue();
        // everything the earlier guard protected is still protected
        assertThat(m.contains("RAISE EXCEPTION 'A received payment event cannot be deleted.'") && m.contains("NEW.body_sha256 IS DISTINCT FROM OLD.body_sha256 OR NEW.received_at IS DISTINCT FROM OLD.received_at")).isTrue();
        assertThat(m.contains("AND OLD.handling IN ('DONE', 'IGNORED') AND NEW.handling = OLD.handling")).isTrue();
        assertThat(m.contains("'PAYMENT_EVENTS_APPLY'") && m.contains("sensitivity = 'FINANCIAL', requires_second_person = false, grantable_by = 'MODULE_ADMIN'")).isTrue();
        assertThat(m.contains("WHERE NOT EXISTS") && m.contains("ON CONFLICT (name) DO NOTHING") && m.contains("token_version = t.token_version + 1")).isTrue();
        assertThat(count(m, "r.name = 'ADMIN'")).isEqualTo(1);
        assertThat(m.contains("DELETE FROM") || m.contains("DROP TABLE")).isFalse();
    }
}
