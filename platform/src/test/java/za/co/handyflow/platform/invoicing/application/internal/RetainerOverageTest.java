package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RetainerOverageTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel)); }

    @Test void onlyHoursOverTheCommitmentAreBillable() {
        assertEquals(d("0.00"), RetainerOverageRules.unbilled(d("40"), d("30"), d("0")));
        assertEquals(d("0.00"), RetainerOverageRules.unbilled(d("40"), d("40"), d("0")));
        assertEquals(d("5.50"), RetainerOverageRules.unbilled(d("40"), d("45.5"), d("0")));
    }

    @Test void hoursAlreadyBilledAreNotBilledAgain() {
        assertEquals(d("2.00"), RetainerOverageRules.unbilled(d("40"), d("47"), d("5")));
        assertEquals(d("0.00"), RetainerOverageRules.unbilled(d("40"), d("45"), d("5")));
        assertEquals(d("0.00"), RetainerOverageRules.unbilled(d("40"), d("43"), d("5")), "never negative");
        assertEquals(d("3.00"), RetainerOverageRules.unbilled(null, d("3"), null));
    }

    @Test void theAmountIsRoundedToTheCent() {
        assertEquals(d("1250.00"), RetainerOverageRules.amountExVat(d("5"), d("250")));
        assertEquals(d("83.33"), RetainerOverageRules.amountExVat(d("0.33"), d("252.50")));
        assertEquals(d("0.00"), RetainerOverageRules.amountExVat(null, d("10")));
    }

    @Test void saysWhyItCannotBeMade() {
        assertNull(RetainerOverageRules.problem("RETAINER", "ISSUED", d("250"), d("2")));
        assertNull(RetainerOverageRules.problem("RETAINER", "PAID", d("250"), d("2")), "a paid retainer can still have extra hours");
        assertNotNull(RetainerOverageRules.problem("STANDARD", "ISSUED", d("250"), d("2")));
        assertEquals("Issue the retainer invoice first.", RetainerOverageRules.problem("RETAINER", "DRAFT", d("250"), d("2")));
        assertNotNull(RetainerOverageRules.problem("RETAINER", "CANCELLED", d("250"), d("2")));
        assertNotNull(RetainerOverageRules.problem("RETAINER", "ISSUED", d("0"), d("2")));
        assertNotNull(RetainerOverageRules.problem("RETAINER", "ISSUED", null, d("2")));
        assertEquals("No hours over the commitment are waiting to be billed.", RetainerOverageRules.problem("RETAINER", "ISSUED", d("250"), d("0.00")));
    }

    @Test void theLineAndTitleAreReadable() {
        assertEquals("5.5 hrs over the 40 hrs committed (FPS-INV-00042)", RetainerOverageRules.description(d("5.50"), d("40.00"), "FPS-INV-00042"));
        assertEquals("Additional hours: Dozer hire", RetainerOverageRules.title(" Dozer hire "));
        assertEquals("Additional hours: Retainer", RetainerOverageRules.title(null));
        assertEquals(255, RetainerOverageRules.title("x".repeat(400)).length());
    }

    @Test void onlyLiveOverageInvoicesCountAsBilled() {
        String s = RetainerOverageRules.BILLED_SQL;
        assertTrue(s.contains("i.deleted_at IS NULL") && s.contains("i.status <> 'CANCELLED'") && s.contains("o.tenant_id = ?"));
        assertEquals(2L, s.chars().filter(c -> c == '?').count());
    }

    @Test void theServiceLocksTheRetainerAndChecksBeforeWriting() throws Exception {
        String s = read("application/internal/RetainerOverageService.java");
        int lock = s.indexOf("FOR UPDATE"), check = s.indexOf("v.problem() != null"), number = s.indexOf("numberGenerator.next"), save = s.indexOf("invoiceRepo.save");
        assertTrue(lock > 0 && lock < check && check < number && number < save, "lock, then check, then take a number, then save");
        assertTrue(s.contains("INSERT INTO inv_retainer_overage") && s.indexOf("INSERT INTO inv_retainer_overage") > save);
        assertTrue(s.contains("vatPolicy.rateFor"), "the company's VAT setting decides the rate");
        assertTrue(s.contains("@Transactional(readOnly = true)"));
    }

    @Test void theEndpointsNeedTheRightPermissions() throws Exception {
        String c = read("api/RetainerOverageController.java");
        int g = c.indexOf("@GetMapping(\"/{id}/overage\")"), p = c.indexOf("@PostMapping(\"/{id}/overage-invoice\")");
        assertTrue(g > 0 && c.substring(g, g + 120).contains("hasAuthority('INVOICE_READ')"));
        assertTrue(p > 0 && c.substring(p, p + 120).contains("hasAuthority('INVOICE_CREATE')"));
        assertTrue(c.contains("featureGuard.requireModule(\"invoicing\")"));
    }

    @Test void theMigrationStopsTheSameInvoiceBeingRecordedTwice() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V995__invoice_retainer_overage.sql"));
        assertTrue(m.contains("UNIQUE INDEX") && m.contains("overage_invoice_id") && m.contains("hours               NUMERIC(10,2)  NOT NULL CHECK (hours > 0)"));
    }
}
