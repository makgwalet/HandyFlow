package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: customer terms are tenant-scoped, validated, and used by every path that sets a due date. */
class CustomerTermsWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void everyIssuingPathPassesTheCustomer() throws Exception {
        for (String f : new String[]{"InvoiceService", "RecurringScheduleService", "QuoteService", "InvoicingScheduler"}) {
            String s = read("application/internal/" + f + ".java");
            assertTrue(s.contains("resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId))"), f);
            assertFalse(s.contains("resolveDueDate(tenantId, today(tenantId))"), f + " still ignores the customer");
        }
        assertTrue(read("application/internal/StatementOfAccountService.java").contains("resolveDueDate(tenantId, inv.getCustomerId(), issuedDate)"));
    }

    @Test void theResolverFallsBackToTheCompanyTerms() throws Exception {
        String s = read("application/internal/InvoicePaymentTermsResolver.java");
        assertTrue(s.contains("return resolveDueDate(tenantId, issueDate);"));
        assertTrue(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)"));
    }

    @Test void savingValidatesAndEveryQueryIsTenantScoped() throws Exception {
        String s = read("application/internal/CustomerTermsService.java");
        assertTrue(s.contains("PaymentTermsRules.problem(terms)"));
        assertEquals(2, s.split("tenant_id = \\?", -1).length - 1, "read and delete");
        assertTrue(s.contains("ON CONFLICT (tenant_id, customer_id)"));
    }

    @Test void endpointsNeedInvoicePermissions() throws Exception {
        String c = read("api/CustomerTermsController.java");
        assertTrue(c.contains("hasAuthority('INVOICE_READ')"));
        assertTrue(c.contains("hasAuthority('INVOICE_SEND')"));
    }
}
