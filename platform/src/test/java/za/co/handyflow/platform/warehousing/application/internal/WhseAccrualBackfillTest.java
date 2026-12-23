package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** The accrual back-fill (0945): which days are allowed, and that the endpoint and service stay narrow and safe. */
class WhseAccrualBackfillTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static final LocalDate YESTERDAY = LocalDate.of(2026, 12, 22);

    private static String code(Supplier<?> call) {
        try { call.get(); return "OK"; } catch (HandyFlowException e) { return e.getErrorCode(); }
    }

    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }

    @Test
    void listsEveryDayOldestFirst() {
        List<LocalDate> d = WhseAccrualBackfillRules.days(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 22), YESTERDAY);
        assertThat(d.size() == 5).isTrue();
        assertThat(d.get(0).equals(LocalDate.of(2026, 12, 18))).isTrue();
        assertThat(d.get(4).equals(YESTERDAY)).isTrue();
    }

    @Test
    void oneDayIsAllowed() {
        assertThat(WhseAccrualBackfillRules.days(YESTERDAY, YESTERDAY, YESTERDAY).size() == 1).isTrue();
    }

    @Test
    void refusesToday_andTheFuture() {
        assertThat(code(() -> WhseAccrualBackfillRules.days(YESTERDAY, YESTERDAY.plusDays(1), YESTERDAY)).equals("BACKFILL_FUTURE")).isTrue();
    }

    @Test
    void refusesALastDayBeforeTheFirst() {
        assertThat(code(() -> WhseAccrualBackfillRules.days(YESTERDAY, YESTERDAY.minusDays(1), YESTERDAY)).equals("BACKFILL_DATES")).isTrue();
    }

    @Test
    void refusesMissingDates() {
        assertThat(code(() -> WhseAccrualBackfillRules.days(null, YESTERDAY, YESTERDAY)).equals("BACKFILL_DATES")).isTrue();
        assertThat(code(() -> WhseAccrualBackfillRules.days(YESTERDAY, null, YESTERDAY)).equals("BACKFILL_DATES")).isTrue();
    }

    @Test
    void capsTheSpan() {
        LocalDate ok = YESTERDAY.minusDays(WhseAccrualBackfillRules.MAX_DAYS - 1);
        assertThat(WhseAccrualBackfillRules.days(ok, YESTERDAY, YESTERDAY).size() == WhseAccrualBackfillRules.MAX_DAYS).isTrue();
        assertThat(code(() -> WhseAccrualBackfillRules.days(ok.minusDays(1), YESTERDAY, YESTERDAY)).equals("BACKFILL_TOO_LONG")).isTrue();
    }

    @Test
    void theEndpointNeedsBillingPrepareOrAdmin() throws Exception {
        String c = read("api/WhseBillingController.java");
        int i = c.indexOf("\"/billing/accrual/backfill\"");
        assertThat(i > 0).isTrue();
        String head = c.substring(i, c.indexOf("public ResponseEntity", i));
        assertThat(head.contains("hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_BILLING_PREPARE')")).isTrue();
        assertThat(head.contains("WAREHOUSING_READ")).isFalse();
        assertThat(head.contains("WAREHOUSING_MANAGE")).isFalse();
    }

    @Test
    void theServiceOnlyCallsTheNightlyAccrualAndWritesNothingItself() throws Exception {
        String s = read("application/internal/WhseAccrualBackfillService.java").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(s.contains("accrualService.accrueForTenant(tenantId, day)")).isTrue();
        for (String bad : new String[] {"Repository", "jdbc", "delete", "Invoice", ".save("}) {
            assertThat(s.contains(bad)).isFalse();
        }
    }
}
