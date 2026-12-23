package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Pallets received (0965): the count rules, that the event is priced like the others, and that the pieces are wired together. */
class WhsePalletRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String code(Runnable r) { try { r.run(); return null; } catch (HandyFlowException e) { return e.getErrorCode(); } }

    @Test
    void countMustBeWholeAndInRange() {
        assertThat(code(() -> WhsePalletRules.checkCount(0))).isNull();
        assertThat(code(() -> WhsePalletRules.checkCount(9999))).isNull();
        assertThat(code(() -> WhsePalletRules.checkCount(10000))).isEqualTo("PALLETS_COUNT");
        assertThat(code(() -> WhsePalletRules.checkCount(-1))).isEqualTo("PALLETS_COUNT");
        assertThat(code(() -> WhsePalletRules.checkCount(null))).isEqualTo("PALLETS_COUNT");
    }

    @Test
    void cancelledOrAlreadyChargedCannotBeChanged() {
        assertThat(code(() -> WhsePalletRules.checkChangeAllowed("EXPECTED", false))).isNull();
        assertThat(code(() -> WhsePalletRules.checkChangeAllowed("RECEIVED", false))).isNull();
        assertThat(code(() -> WhsePalletRules.checkChangeAllowed("CANCELLED", false))).isEqualTo("PALLETS_CANCELLED");
        assertThat(code(() -> WhsePalletRules.checkChangeAllowed("RECEIVED", true))).isEqualTo("PALLETS_CHARGED");
    }

    @Test
    void palletsAreAPricedEventChargedPerPallet() {
        assertThat(WhseActivityRules.RATED_EVENTS.contains("PALLET_RECEIVED")).isTrue();
        UUID client = UUID.randomUUID();
        WhseActivityRules.Rate rate = new WhseActivityRules.Rate(UUID.randomUUID(), "PALLET_RECEIVED", new BigDecimal("12.50"), LocalDate.of(2026, 1, 1));
        WhseActivityRules.Event ev = new WhseActivityRules.Event("PALLET_RECEIVED", "INBOUND_SHIPMENT", UUID.randomUUID(), client, LocalDate.of(2026, 12, 20), new BigDecimal("8"));
        List<WhseActivityRules.NewCharge> plan = WhseActivityRules.plan(List.of(ev), Map.of(client, List.of(rate)));
        assertThat(plan.size()).isEqualTo(1);
        assertThat(plan.get(0).amount().compareTo(new BigDecimal("100.00")) == 0).isTrue();
        // no price in force: nothing is charged
        assertThat(WhseActivityRules.plan(List.of(ev), Map.of(client, List.<WhseActivityRules.Rate>of())).isEmpty()).isTrue();
        assertThat(code(() -> WhseActivityRules.checkRate("PALLET_RECEIVED", new BigDecimal("1"), LocalDate.of(2026, 12, 24), null, LocalDate.of(2026, 12, 23)))).isNull();
    }

    @Test
    void theNightlyJobChargesOnlyPositiveCountsOfFullyReceivedShipments() throws Exception {
        String job = strip(read("application/internal/WhseActivityAccrualService.java"));
        assertThat(job.contains("pallets_received FROM whse_inbound_shipments")).isTrue();
        assertThat(job.contains("status = 'RECEIVED' AND received_date = ?")).isTrue();
        assertThat(job.contains("!rs.wasNull() && pallets > 0")).isTrue();
        assertThat(job.contains("new WhseActivityRules.Event(\"PALLET_RECEIVED\", \"INBOUND_SHIPMENT\"")).isTrue();
        assertThat(job.contains("date, BigDecimal.valueOf(pallets)))")).isTrue();
    }

    @Test
    void theServiceAuditsFreezesAfterChargeAndStaysInsideTheTenant() throws Exception {
        String svc = strip(read("application/internal/WhsePalletService.java"));
        assertThat(svc.contains("'STAFF', ?, ?, 'WHSE_PALLETS_RECORDED', 'WHSE_INBOUND_SHIPMENT'")).isTrue();
        assertThat(svc.contains("WhsePalletRules.checkChangeAllowed(")).isTrue();
        assertThat(svc.contains("event_type = 'PALLET_RECEIVED' AND source_type = 'INBOUND_SHIPMENT' AND source_id = ?")).isTrue();
        assertThat(svc.contains("FOR UPDATE")).isTrue();
        for (String sql : svc.split("jdbc\\.")) {
            if (sql.contains("whse_inbound_shipments") || sql.contains("whse_activity_accruals")) assertThat(sql.contains("tenant_id")).isTrue();
        }
        String ctl = strip(read("api/WhsePalletController.java"));
        assertThat(ctl.contains("WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN")).isTrue();
        assertThat(ctl.contains("@Max(9999)")).isTrue();
    }

    @Test
    void theMigrationAddsTheColumnTheLimitAndTheEvent() throws Exception {
        String sql = strip(Files.readString(Path.of("src/main/resources/db/migration/V1487__warehousing_pallets_received.sql")).replaceAll("(?m)^--.*$", ""));
        assertThat(sql.contains("ADD COLUMN IF NOT EXISTS pallets_received INTEGER")).isTrue();
        assertThat(java.util.regex.Pattern.compile("pallets_received >= 0 AND pallets_received <= 9999\\)").matcher(sql).find()).isTrue();
        assertThat(sql.contains("chk_whse_activity_rate_event")).isTrue();
        assertThat(sql.contains("chk_whse_activity_accrual_event")).isTrue();
        assertThat(sql.contains("'PALLET_RECEIVED'")).isTrue();
        assertThat(java.util.regex.Pattern.compile("chk_whse_activity_accrual_event\\s+CHECK \\(event_type IN \\([^)]*'PALLET_RECEIVED'[^)]*'MANUAL'").matcher(sql).find()).isTrue();
        assertThat(java.util.regex.Pattern.compile("chk_whse_activity_rate_event\\s+CHECK \\(event_type IN \\([^)]*'PALLET_RECEIVED'").matcher(sql).find()).isTrue();
    }
}
