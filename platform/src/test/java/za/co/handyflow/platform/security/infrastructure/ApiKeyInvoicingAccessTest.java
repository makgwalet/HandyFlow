package za.co.handyflow.platform.security.infrastructure;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ApiKeyInvoicingAccessTest {

    private static final List<String> INV = List.of("/api/v1/invoicing/invoices");

    @Test void invoicingNeedsAnExplicitScope() {
        assertFalse(ApiKeyAccess.inScope("/api/v1/invoicing/invoices", null));
        assertFalse(ApiKeyAccess.inScope("/api/v1/invoicing/invoices", List.of()));
        assertFalse(ApiKeyAccess.inScope("/api/v1/invoicing/invoices", List.of("/api/v1/security/")));
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/invoices", INV));
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/invoices/abc/pdf", INV));
    }

    @Test void onlyTheReadableAreasAreReachable() {
        List<String> wide = List.of("/api/v1/invoicing/");
        for (String p : List.of("/api/v1/invoicing/settings", "/api/v1/invoicing/branches", "/api/v1/invoicing/custom-fields", "/api/v1/invoicing/opening-debtors",
                "/api/v1/invoicing/invoicesX", "/api/v1/invoicing/invoices/../settings", "/api/v1/invoicing//invoices")) {
            assertFalse(ApiKeyAccess.inScope(p, wide), p);
        }
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/quotes", wide));
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/receipts/x", wide));
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/credit-notes", wide));
        assertTrue(ApiKeyAccess.inScope("/api/v1/invoicing/export/accounting", wide));
    }

    @Test void aScopeForOneAreaDoesNotGrantAnother() {
        assertFalse(ApiKeyAccess.inScope("/api/v1/invoicing/quotes", INV));
    }

    @Test void invoicingIsReadOnlyForEveryKey() {
        assertTrue(ApiKeyAccess.methodAllowed("/api/v1/invoicing/invoices", "GET"));
        assertFalse(ApiKeyAccess.methodAllowed("/api/v1/invoicing/invoices", "POST"));
        assertFalse(ApiKeyAccess.methodAllowed("/api/v1/invoicing/invoices/1", "DELETE"));
        assertTrue(ApiKeyAccess.methodAllowed("/api/v1/security/sites", "POST"), "security paths keep their own rules");
    }

    @Test void authoritiesFollowThePath() {
        assertEquals(Set.of("INVOICE_READ"), ApiKeyAccess.authoritiesFor("/api/v1/invoicing/invoices", false));
        assertEquals(Set.of("SECURITY_READ"), ApiKeyAccess.authoritiesFor("/api/v1/security/sites", true));
        assertEquals(Set.of("SECURITY_READ", "SECURITY_MANAGE"), ApiKeyAccess.authoritiesFor("/api/v1/security/sites", false));
    }

    @Test void scopeValidation() {
        assertNull(ApiKeyAccess.scopeProblem(List.of("/api/v1/invoicing/invoices", "/api/v1/security/reports")));
        assertNotNull(ApiKeyAccess.scopeProblem(List.of("/api/v1/invoicing/settings")));
        assertNotNull(ApiKeyAccess.scopeProblem(List.of("/api/v1/invoicing/")));
        assertNotNull(ApiKeyAccess.scopeProblem(List.of("/api/v1/invoicing/invoices/../settings")));
    }

    @Test void filterUsesTheRules() throws Exception {
        String f = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/infrastructure/ApiKeyAuthFilter.java"));
        assertTrue(f.contains("ApiKeyAccess.methodAllowed"));
        assertTrue(f.contains("ApiKeyAccess.authoritiesFor"));
    }
}
