package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Activity billing, part 1 (0950): the pure rules, and that the service and controller stay inside their limits. */
class WhseActivityRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }

    private static String code(Runnable call) {
        try { call.run(); return "OK"; } catch (HandyFlowException e) { return e.getErrorCode(); }
    }

    private static WhseActivityRules.Rate rate(String type, String price, LocalDate from) {
        return new WhseActivityRules.Rate(UUID.randomUUID(), type, n(price), from);
    }

    @Test
    void thePriceInForceIsTheLatestOneThatHasStarted() {
        List<WhseActivityRules.Rate> rates = List.of(rate("ORDER", "5.00", LocalDate.of(2026, 1, 1)), rate("ORDER", "6.50", LocalDate.of(2026, 12, 1)),
                rate("ORDER", "9.00", LocalDate.of(2027, 1, 1)), rate("RECEIPT", "40", LocalDate.of(2026, 1, 1)));
        assertThat(WhseActivityRules.priceFor(rates, "ORDER", LocalDate.of(2026, 12, 23)).unitPrice().compareTo(n("6.50")) == 0).isTrue();
        assertThat(WhseActivityRules.priceFor(rates, "ORDER", LocalDate.of(2026, 11, 30)).unitPrice().compareTo(n("5.00")) == 0).isTrue();
        assertThat(WhseActivityRules.priceFor(rates, "ORDER", LocalDate.of(2027, 1, 1)).unitPrice().compareTo(n("9.00")) == 0).isTrue();
    }

    @Test
    void withNoPriceStartedNothingIsCharged() {
        List<WhseActivityRules.Rate> rates = List.of(rate("ORDER", "5.00", LocalDate.of(2027, 1, 1)));
        assertThat(WhseActivityRules.priceFor(rates, "ORDER", LocalDate.of(2026, 12, 31)) == null).isTrue();
        assertThat(WhseActivityRules.priceFor(rates, "RECEIPT", LocalDate.of(2027, 6, 1)) == null).isTrue();
        assertThat(WhseActivityRules.priceFor(List.of(), "ORDER", TODAY) == null).isTrue();
    }

    @Test
    void anAmountIsQuantityTimesPriceToFourDecimals() {
        assertThat(WhseActivityRules.amount(n("3"), n("12.5000")).compareTo(n("37.5")) == 0).isTrue();
        assertThat(WhseActivityRules.amount(n("0.333"), n("1.0001")).toPlainString().equals("0.3330")).isTrue();
        assertThat(WhseActivityRules.amount(n("2.5"), n("0")).compareTo(BigDecimal.ZERO) == 0).isTrue();
    }

    @Test
    void aPriceNeedsAKnownEventAPositiveOrZeroPriceAndAStartFromTodayOn() {
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("5"), TODAY, null, TODAY)).equals("OK")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("PALLET", n("5"), TODAY, null, TODAY)).equals("ACTIVITY_EVENT")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("MANUAL", n("5"), TODAY, null, TODAY)).equals("ACTIVITY_EVENT")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate(null, n("5"), TODAY, null, TODAY)).equals("ACTIVITY_EVENT")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("-1"), TODAY, null, TODAY)).equals("ACTIVITY_PRICE")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("1.00001"), TODAY, null, TODAY)).equals("ACTIVITY_PRICE")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("5"), TODAY.minusDays(1), null, TODAY)).equals("ACTIVITY_DATE")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("5"), null, null, TODAY)).equals("ACTIVITY_DATE")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("ORDER", n("0"), TODAY, null, TODAY)).equals("OK")).isTrue();
    }

    @Test
    void aManualChargeNeedsADescriptionAPositiveQuantityAndAPastOrCurrentDay() {
        assertThat(code(() -> WhseActivityRules.checkManualCharge("Labelling 200 units", n("200"), n("1.2"), TODAY, TODAY)).equals("OK")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("abc", n("1"), n("1"), TODAY, TODAY)).equals("ACTIVITY_DESCRIPTION")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge(null, n("1"), n("1"), TODAY, TODAY)).equals("ACTIVITY_DESCRIPTION")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("x".repeat(201), n("1"), n("1"), TODAY, TODAY)).equals("ACTIVITY_DESCRIPTION")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("Kitting job", n("0"), n("1"), TODAY, TODAY)).equals("ACTIVITY_QUANTITY")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("Kitting job", n("1.0001"), n("1"), TODAY, TODAY)).equals("ACTIVITY_QUANTITY")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("Kitting job", n("1"), n("-2"), TODAY, TODAY)).equals("ACTIVITY_PRICE")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkManualCharge("Kitting job", n("1"), n("2"), TODAY.plusDays(1), TODAY)).equals("ACTIVITY_DATE")).isTrue();
    }

    @Test
    void aReasonNeedsFiveCharacters() {
        assertThat(code(() -> WhseActivityRules.checkReason("ok")).equals("ACTIVITY_REASON")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkReason("     ")).equals("ACTIVITY_REASON")).isTrue();
        assertThat(code(() -> WhseActivityRules.checkReason("Contract signed")).equals("OK")).isTrue();
    }

    @Test
    void theControllerGuardsEveryEndpointAndKeepsPricesAndChargesApart() throws Exception {
        String c = read("api/WhseActivityBillingController.java");
        assertThat(c.split("@PreAuthorize\\(").length - 1).isEqualTo(6);
        assertThat(c.contains("PRICES = \"hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_TARIFF_MANAGE')\"")).isTrue();
        assertThat(c.contains("CHARGES = \"hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_BILLING_PREPARE')\"")).isTrue();
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        int rate = c.indexOf("\"/clients/{clientId}/activity-rates\"");
        int sw = c.indexOf("@PutMapping(\"/clients/{clientId}/activity-billing\")");
        int charge = c.indexOf("@PostMapping(\"/clients/{clientId}/activity-charges\")");
        assertThat(c.substring(rate, c.indexOf("public", rate)).contains("@PreAuthorize(PRICES)")).isTrue();
        assertThat(c.substring(sw, c.indexOf("public", sw)).contains("@PreAuthorize(PRICES)")).isTrue();
        assertThat(c.substring(charge, c.indexOf("public", charge)).contains("@PreAuthorize(CHARGES)")).isTrue();
    }

    @Test
    void theServiceNeverEditsOrDeletesAPriceOrACharge() throws Exception {
        String s = read("application/internal/WhseActivityBillingService.java").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(s.contains("DELETE")).isFalse();
        assertThat(s.contains("UPDATE whse_activity")).isFalse();
        assertThat(s.contains("UPDATE whse_clients SET activity_billing = ?")).isTrue();
        assertThat(s.contains("INSERT INTO audit_events")).isTrue();
        // every read is limited to the caller's tenant: each FROM whse_ is followed, in the same statement, by tenant_id = ?
        int at = 0, reads = 0;
        while ((at = s.indexOf("FROM whse_", at)) > -1) {
            int end = s.indexOf(";", at);
            assertThat(s.substring(at, end).contains("tenant_id = ?")).as(s.substring(at, Math.min(end, at + 60))).isTrue();
            reads++; at++;
        }
        assertThat(reads).isEqualTo(4);
        assertThat(s.contains("ACTIVITY_BILLING_OFF")).isTrue();
    }

    @Test
    void theMigrationIsOffByDefaultAndKeepsFiguresFrozen() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1482__warehousing_activity_billing.sql"));
        assertThat(m.contains("activity_billing BOOLEAN NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(m.contains("CREATE TRIGGER trg_whse_activity_rates_guard BEFORE UPDATE OR DELETE")).isTrue();
        assertThat(m.contains("CREATE TRIGGER trg_whse_activity_accruals_guard BEFORE UPDATE OR DELETE")).isTrue();
        assertThat(m.contains("UNIQUE (tenant_id, event_type, source_type, source_id)")).isTrue();
        assertThat(m.contains("amount = round(quantity * unit_price, 4)")).isTrue();
    }

    // ---- 0951: which events become charges ----

    private static WhseActivityRules.Event ev(String type, UUID client, String qty, LocalDate day) {
        return new WhseActivityRules.Event(type, "OUTBOUND_ORDER", UUID.randomUUID(), client, day, n(qty));
    }

    @Test
    void anEventIsChargedAtThePriceInForceOnItsDay() {
        UUID c = UUID.randomUUID();
        java.util.Map<UUID, List<WhseActivityRules.Rate>> rates = java.util.Map.of(c, List.of(
                rate("UNIT_PICKED", "0.50", LocalDate.of(2026, 1, 1)), rate("UNIT_PICKED", "0.75", LocalDate.of(2026, 12, 20))));
        List<WhseActivityRules.NewCharge> out = WhseActivityRules.plan(List.of(ev("UNIT_PICKED", c, "40", LocalDate.of(2026, 12, 22)),
                ev("UNIT_PICKED", c, "40", LocalDate.of(2026, 12, 10))), rates);
        assertThat(out.size() == 2).isTrue();
        assertThat(out.get(0).amount().compareTo(n("30")) == 0).isTrue();
        assertThat(out.get(1).amount().compareTo(n("20")) == 0).isTrue();
    }

    @Test
    void noPriceMeansNoChargeAndAZeroPriceMeansNoChargeRow() {
        UUID c = UUID.randomUUID();
        java.util.Map<UUID, List<WhseActivityRules.Rate>> rates = java.util.Map.of(c, List.of(rate("ORDER", "0", LocalDate.of(2026, 1, 1))));
        assertThat(WhseActivityRules.plan(List.of(ev("ORDER", c, "1", TODAY)), rates).isEmpty()).isTrue();
        assertThat(WhseActivityRules.plan(List.of(ev("RECEIPT", c, "1", TODAY)), rates).isEmpty()).isTrue();
        assertThat(WhseActivityRules.plan(List.of(ev("ORDER", UUID.randomUUID(), "1", TODAY)), rates).isEmpty()).isTrue();
    }

    @Test
    void anotherClientsPriceIsNeverUsed() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        java.util.Map<UUID, List<WhseActivityRules.Rate>> rates = java.util.Map.of(a, List.of(rate("ORDER", "9", LocalDate.of(2026, 1, 1))));
        assertThat(WhseActivityRules.plan(List.of(ev("ORDER", b, "1", TODAY)), rates).isEmpty()).isTrue();
        assertThat(WhseActivityRules.plan(List.of(ev("ORDER", a, "1", TODAY)), rates).size() == 1).isTrue();
    }

    @Test
    void anEventWithNothingInItIsSkipped() {
        UUID c = UUID.randomUUID();
        java.util.Map<UUID, List<WhseActivityRules.Rate>> rates = java.util.Map.of(c, List.of(rate("CARTON_PACKED", "4", LocalDate.of(2026, 1, 1))));
        assertThat(WhseActivityRules.plan(List.of(ev("CARTON_PACKED", c, "0", TODAY)), rates).isEmpty()).isTrue();
        assertThat(WhseActivityRules.plan(List.of(new WhseActivityRules.Event("CARTON_PACKED", "X", UUID.randomUUID(), c, TODAY, null)), rates).isEmpty()).isTrue();
        assertThat(WhseActivityRules.plan(List.of(ev("CARTON_PACKED", c, "-1", TODAY)), rates).isEmpty()).isTrue();
    }

    @Test
    void theAccrualServiceOnlyInsertsAndNeverChargesTwice() throws Exception {
        String s = read("application/internal/WhseActivityAccrualService.java").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(s.contains("ON CONFLICT (tenant_id, event_type, source_type, source_id) DO NOTHING")).isTrue();
        assertThat(s.contains("UPDATE")).isFalse();
        assertThat(s.contains("DELETE")).isFalse();
        assertThat(s.contains("AND activity_billing")).isTrue();
        assertThat(s.split("enabled\\.contains\\(client\\)", -1).length - 1).as("both the receipts and the orders are filtered to switched-on clients").isEqualTo(2);
        assertThat(s.contains("status = 'RECEIVED' AND received_date = ?")).isTrue();
        assertThat(s.contains("o.status = 'SHIPPED' AND o.shipped_date = ?")).isTrue();
        int at = 0, reads = 0;
        while ((at = s.indexOf("FROM whse_", at)) > -1) {
            int end = Math.min(s.indexOf("\"", at), s.length());
            assertThat(s.substring(at, end).contains("tenant_id")).as(s.substring(at, Math.min(end, at + 50))).isTrue();
            reads++; at++;
        }
        assertThat(reads >= 5).isTrue();
    }

    @Test
    void theNightlyJobAndTheBackFillBothRunTheActivityAccrualInItsOwnTryBlock() throws Exception {
        String j = read("application/internal/WhseStorageAccrualScheduler.java");
        assertThat(j.contains("activityAccrualService.accrueForTenant(profile.getTenantId(), day)")).isTrue();
        int storage = j.indexOf("accrualService.accrueForTenant(profile.getTenantId(), day)");
        int activity = j.indexOf("activityAccrualService.accrueForTenant");
        assertThat(j.substring(storage, activity).contains("catch (Exception e)")).isTrue();
        String b = read("application/internal/WhseAccrualBackfillService.java");
        assertThat(b.contains("activityAccrualService.accrueForTenant(tenantId, day)")).isTrue();
    }

    // ---- 0952: charges reach the invoice ----

    @Test
    void anInvoiceTotalIsTheSumToTwoDecimals() {
        assertThat(WhseActivityRules.total(List.of(n("6.5000"), n("6.5000"), n("0.0049"))).toPlainString().equals("13.00")).isTrue();
        assertThat(WhseActivityRules.total(List.of(n("0.0050"))).toPlainString().equals("0.01")).isTrue();
        assertThat(WhseActivityRules.total(List.of()).toPlainString().equals("0.00")).isTrue();
    }

    @Test
    void aSwitchedOnClientIsBilledFromItsChargesAndEveryoneElseKeepsTheEstimate() throws Exception {
        String b = read("application/internal/WhseBillingService.java");
        int on = b.indexOf("if (activityInvoicing != null && activityInvoicing.enabled(tenantId, clientId)) {");
        assertThat(on > 0).isTrue();
        int elseAt = b.indexOf("} else {", on);
        int legacy = b.indexOf("computeHandlingFee(tenantId, clientId, client, profile, periodStart)", on);
        assertThat(elseAt > on && legacy > elseAt).as("the estimate is only in the else branch").isTrue();
        assertThat(b.substring(on, elseAt).contains("computeHandlingFee")).isFalse();
        assertThat(b.substring(on, elseAt).contains("pick(tenantId, clientId, periodEnd)")).isTrue();
        assertThat(b.contains("private WhseActivityInvoiceService activityInvoicing;")).isTrue();
        assertThat(b.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private WhseActivityInvoiceService")).isTrue();
    }

    @Test
    void chargesAreLinkedAfterTheInvoiceRowExistsAndReleasedOnRejection() throws Exception {
        String b = read("application/internal/WhseBillingService.java");
        int flush = b.indexOf("invoiceRepository.flush();");
        int attach = b.indexOf("activityInvoicing.attach(tenantId, activityChargeIds, invoice.getId())");
        assertThat(flush > 0 && attach > flush).isTrue();
        int reject = b.indexOf("public WhseBillingInvoice rejectInvoice");
        assertThat(b.indexOf("activityInvoicing.release(tenantId, invoice.getId())", reject) > reject).isTrue();
        // approving never touches the charges
        int approve = b.indexOf("public WhseBillingInvoice approveInvoice");
        assertThat(b.substring(approve, reject).contains("activityInvoicing")).isFalse();
    }

    @Test
    void theInvoiceLinkOnlyMovesTheLinkAndOnlyForTheCallersTenant() throws Exception {
        String s = read("application/internal/WhseActivityInvoiceService.java").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(s.contains("DELETE")).isFalse();
        assertThat(s.contains("INSERT")).isFalse();
        for (String stmt : s.split("jdbc\\.(query|update)\\(")) {
            if (stmt.contains("whse_activity_accruals") || stmt.contains("FROM whse_clients")) assertThat(stmt.substring(0, Math.min(stmt.length(), 400)).contains("tenant_id = ?")).as(stmt.substring(0, Math.min(60, stmt.length()))).isTrue();
        }
        assertThat(s.contains("billing_invoice_id IS NULL AND event_date <= ?")).isTrue();
        assertThat(s.contains("AND billing_invoice_id IS NULL\"")).isTrue();
        assertThat(s.contains("if (n != 1) throw new IllegalStateException")).isTrue();
        assertThat(s.contains("SET billing_invoice_id = NULL WHERE tenant_id = ? AND billing_invoice_id = ?")).isTrue();
    }

    @Test
    void theInvoiceChargeListIsGuardedAndTenantFiltered() throws Exception {
        String c = read("api/WhseActivityBillingController.java");
        int at = c.indexOf("@GetMapping(\"/billing-invoices/{invoiceId}/activity-charges\")");
        assertThat(at > 0 && c.substring(at, c.indexOf("public", at)).contains("@PreAuthorize(READ)")).isTrue();
        String s = read("application/internal/WhseActivityBillingService.java");
        assertThat(s.contains("WHERE tenant_id = ? AND billing_invoice_id = ?")).isTrue();
    }
}
