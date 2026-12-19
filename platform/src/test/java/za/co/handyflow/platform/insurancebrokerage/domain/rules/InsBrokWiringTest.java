package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the source to make sure the rules are really used where the audit said they were missing. */
class InsBrokWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/insurancebrokerage/";

    private static String src(String rel) throws IOException { return Files.readString(Path.of(BASE + rel)); }

    /** The text of one method, from its signature to the next method at the same indent. */
    private static String method(String file, String signature) throws IOException {
        String s = src(file);
        int at = s.indexOf(signature);
        assertThat(at).as("method " + signature).isGreaterThan(-1);
        int end = s.indexOf("\n    @", at + signature.length());
        int end2 = s.indexOf("\n    public ", at + signature.length());
        int stop = Math.min(end < 0 ? s.length() : end, end2 < 0 ? s.length() : end2);
        return s.substring(at, stop);
    }

    @Test
    void createQuoteChecksTheDetailsAndOwnership() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy createQuote(");
        assertThat(m).contains("InsBrokRules.requirePolicy(");
        assertThat(m).contains("requireOwnClientAndInsurer(");
    }

    @Test
    void updateChecksTheDetailsAndAChangedInsurer() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy update(");
        assertThat(m).contains("InsBrokRules.requirePolicy(");
        assertThat(m).contains("insurerService.findActive(");
    }

    @Test
    void renewChecksItsFigures() throws IOException {
        assertThat(method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy renew(")).contains("InsBrokRules.requireRenewal(");
    }

    @Test
    void theOwnershipCheckRefusesSwitchedOffRecords() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "private void requireOwnClientAndInsurer(");
        assertThat(m).contains("clientService.findActive(").contains("insurerService.findActive(");
        assertThat(m).contains(".isActive()");
    }

    @Test
    void theRenewalChainWalksTheWholeHistory() throws IOException {
        String m = method("application/internal/InsBrokPolicyService.java", "public List<InsBrokPolicy> renewalChain(");
        assertThat(m).contains("InsBrokRules.chainRoot(").contains("MAX_CHAIN");
    }

    @Test
    void clientsAreChecked() throws IOException {
        String s = src("application/internal/InsBrokClientService.java");
        assertThat(s.split("InsBrokRules.requireClient\\(", -1).length - 1).isEqualTo(2);
    }

    @Test
    void aPaymentIsGuardedAndKept() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java",
                "public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy)");
        assertThat(m).contains("InsBrokRules.requirePayment(");
        assertThat(m).contains("INSERT INTO insbrok_commission_payments");
        assertThat(m).contains("tenant_id");
    }

    @Test
    void thePaymentListIsTenantScopedAndReadable() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java", "public List<java.util.Map<String, Object>> payments(");
        assertThat(m).contains("findActive(tenantId, id)").contains("WHERE tenant_id = ?");
        String c = src("api/InsBrokCommissionInvoiceController.java");
        int at = c.indexOf("\"/commission-invoices/{id}/payments\")\n    @PreAuthorize(\"hasAnyAuthority('INSURANCEBROKERAGE_READ'");
        assertThat(at).isGreaterThan(-1);
    }

    @Test
    void theControllerPassesWhoRecordedIt() throws IOException {
        assertThat(src("api/InsBrokCommissionInvoiceController.java")).contains("TenantContext.getCurrentUserId()");
    }

    @Test
    void theMigrationKeepsPaymentsPerTenant() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1372__insbrok_commission_payments.sql"));
        assertThat(s).contains("tenant_id").contains("CHECK (amount > 0)").contains("IF NOT EXISTS");
    }

    @Test
    void theInvoiceTakesItsVatFromTheCompanySetting() throws IOException {
        String m = method("application/internal/InsBrokCommissionInvoiceService.java", "public InsBrokCommissionInvoice issueForPolicy(");
        assertThat(m).contains("InsBrokRules.vat(commission, settingsService.vatRatePct(tenantId))");
        assertThat(m).doesNotContain("vatAmount = BigDecimal.ZERO");
    }

    @Test
    void theSettingIsPerCompanyAndCheckedBeforeSaving() throws IOException {
        String s = src("application/internal/InsBrokSettingsService.java");
        assertThat(s).contains("WHERE tenant_id = ?").contains("InsBrokRules.requireVatRate(").contains("ON CONFLICT (tenant_id)");
        assertThat(s).contains("return rows.isEmpty() ? BigDecimal.ZERO");
    }

    @Test
    void onlyAnAdminMayChangeTheSetting() throws IOException {
        String c = src("api/InsBrokSettingsController.java");
        int put = c.indexOf("@PutMapping");
        assertThat(c.substring(put, put + 120)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
    }

    @Test
    void theSettingsMigrationDefaultsToZero() throws IOException {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1373__insbrok_settings.sql"));
        assertThat(s).contains("DEFAULT 0").contains("tenant_id").contains("IF NOT EXISTS");
    }

    @Test
    void activationAndRenewalRecordExpectedCommissionAndRespectTheInvoiceSetting() throws IOException {
        String s = src("application/internal/InsBrokPolicyService.java");
        assertThat(s.split("issueCommission\\(", -1).length - 1).isEqualTo(3); // two calls and the method itself
        String m = method("application/internal/InsBrokPolicyService.java", "private void issueCommission(");
        assertThat(m).contains("expectedCommissionService.recordForPolicy(");
        assertThat(m).contains("if (settingsService.clientInvoiceOnActivation(tenantId))");
        assertThat(m).contains("commissionInvoiceService.issueForPolicy(");
        assertThat(s.indexOf("commissionInvoiceService.issueForPolicy(")).isEqualTo(s.lastIndexOf("commissionInvoiceService.issueForPolicy("));
    }

    @Test
    void theClientInvoiceStaysOnUnlessSwitchedOff() throws IOException {
        String s = src("application/internal/InsBrokSettingsService.java");
        assertThat(s).contains("return rows.isEmpty() || rows.get(0)");
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1374__insbrok_agreements_expected.sql"));
        assertThat(sql).contains("client_invoice_on_activation BOOLEAN NOT NULL DEFAULT true");
    }

    @Test
    void cancellingAPolicyVoidsItsExpectedCommission() throws IOException {
        assertThat(method("application/internal/InsBrokPolicyService.java", "public InsBrokPolicy cancel(")).contains("voidForPolicy(");
        String v = method("application/internal/InsBrokExpectedCommissionService.java", "public void voidForPolicy(");
        assertThat(v).contains("tenant_id = ?").contains("'VOID'");
    }

    @Test
    void agreementsAreTenantScopedCheckedAndNeverEdited() throws IOException {
        String s = src("application/internal/InsBrokCommissionAgreementService.java");
        assertThat(s).contains("InsBrokRules.requireAgreement(").contains("insurerService.findActive(").contains("InsBrokRules.overlaps(");
        assertThat(s).doesNotContain("SET rate_pct");
        assertThat(s.split("tenant_id = \\?", -1).length - 1).isGreaterThanOrEqualTo(4);
    }

    @Test
    void onlyAnAdminMayChangeAgreements() throws IOException {
        String c = src("api/InsBrokAgreementController.java");
        for (String route : new String[] {"@PostMapping(\"/commission-agreements\")", "@PostMapping(\"/commission-agreements/{id}/end\")"}) {
            int at = c.indexOf(route);
            assertThat(at).as(route).isGreaterThan(-1);
            assertThat(c.substring(at, at + 130)).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')");
        }
    }

    @Test
    void expectedCommissionPostsNothingToAccounting() throws IOException {
        String s = src("application/internal/InsBrokExpectedCommissionService.java");
        assertThat(s).doesNotContain("AccountingFacade").doesNotContain("journal");
    }
}
