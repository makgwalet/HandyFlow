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
        assertThat(c.split("@PreAuthorize\\(").length - 1).isEqualTo(5);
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
        assertThat(reads).isEqualTo(3);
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
}
