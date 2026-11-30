package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BillingRunTest {

    private static final UUID KEY = UUID.randomUUID(), A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void customersAreDistinctAndOrdered() {
        assertEquals(List.of(A, B), BillingRunRules.distinct(Arrays.asList(A, null, B, A)));
        assertEquals(List.of(), BillingRunRules.distinct(null));
    }

    @Test void checks() {
        assertNull(BillingRunRules.problem(KEY, "Rent {month}", List.of(A, B), 2));
        assertNotNull(BillingRunRules.problem(null, "t", List.of(A), 1));
        assertNotNull(BillingRunRules.problem(KEY, " ", List.of(A), 1));
        assertNotNull(BillingRunRules.problem(KEY, "t", List.of(), 1));
        assertNotNull(BillingRunRules.problem(KEY, "t", Arrays.asList((UUID) null), 1));
        assertNotNull(BillingRunRules.problem(KEY, "t", List.of(A), 0));
        assertNotNull(BillingRunRules.problem(KEY, "t", List.of(A), 51));
        assertNotNull(BillingRunRules.problem(KEY, "x".repeat(256), List.of(A), 1));
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i < 201; i++) many.add(UUID.randomUUID());
        assertNotNull(BillingRunRules.problem(KEY, "t", many, 1));
        assertNull(BillingRunRules.problem(KEY, "t", many.subList(0, 200), 1));
        List<UUID> dup = new ArrayList<>(many.subList(0, 200));
        dup.add(dup.get(0));
        assertNull(BillingRunRules.problem(KEY, "t", dup, 1), "a repeated customer is billed once, so it does not count twice");
    }

    @Test void titles() {
        LocalDate d = LocalDate.of(2026, 11, 30);
        assertEquals("Rent November 2026 - Acme", BillingRunRules.title("Rent {month} - {customer}", "Acme", d));
        assertEquals("Retainer", BillingRunRules.title("  Retainer ", "Acme", d));
        assertEquals("Hosting for", BillingRunRules.title("Hosting for {customer}", null, d));
        assertEquals(255, BillingRunRules.title("x".repeat(400), "A", d).length());
    }

    @Test void errorText() {
        assertEquals("Boom", BillingRunRules.errorText(new RuntimeException("Boom")));
        assertEquals("RuntimeException", BillingRunRules.errorText(new RuntimeException()));
        assertEquals(300, BillingRunRules.errorText(new RuntimeException("y".repeat(500))).length());
    }

    @Test void wiring() throws Exception {
        String root = "src/main/java/za/co/handyflow/platform/invoicing/";
        String svc = Files.readString(Path.of(root + "application/internal/BillingRunService.java"));
        assertFalse(svc.contains("@Transactional"), "each invoice is saved on its own");
        assertTrue(svc.contains("ON CONFLICT (tenant_id, run_key) DO NOTHING"));
        assertTrue(svc.contains("approval.issue("), "issuing follows the approval rule");
        assertTrue(svc.contains("r.tenant_id = ?"));
        String ctl = Files.readString(Path.of(root + "api/BillingRunController.java"));
        assertTrue(ctl.contains("INVOICE_CREATE"));
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1011__billing_runs.sql"));
        assertTrue(mig.contains("UNIQUE (tenant_id, run_key)"));
        assertFalse(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/infrastructure/ApiKeyAccess.java")).contains("billing-runs"), "API keys cannot start a run");
    }
}
