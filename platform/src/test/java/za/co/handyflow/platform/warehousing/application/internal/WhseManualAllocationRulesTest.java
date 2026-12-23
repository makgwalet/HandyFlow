package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.warehousing.application.internal.WhseManualAllocationRules.Option;
import za.co.handyflow.platform.warehousing.application.internal.WhseManualAllocationRules.Piece;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Choosing stock by hand: what may be chosen, that the pieces must add up, and how the service and endpoints are wired. */
class WhseManualAllocationRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Option opt(UUID id, String status, boolean blocked, LocalDate expiry, String free) {
        return new Option(id, UUID.randomUUID(), "L-" + id.toString().substring(35), expiry, blocked, UUID.randomUUID(), "A-01", status, new BigDecimal(free));
    }

    private static Map<UUID, Option> map(Option... os) {
        Map<UUID, Option> m = new LinkedHashMap<>();
        for (Option o : os) m.put(o.inventoryId(), o);
        return m;
    }

    private static String code(Runnable r) {
        try { r.run(); return "NONE"; } catch (HandyFlowException e) { return e.getErrorCode(); }
    }

    private static String codeOf(List<Piece> p, String required, Map<UUID, Option> m, Integer shelf) {
        return code(() -> WhseManualAllocationRules.check(p, new BigDecimal(required), m, TODAY, shelf));
    }

    private static Piece piece(UUID id, String q) { return new Piece(id, new BigDecimal(q)); }

    @Test void aGoodChoiceAcrossTwoPositionsIsAccepted() {
        Map<UUID, Option> m = map(opt(A, "AVAILABLE", false, TODAY.plusDays(90), "6"), opt(B, "AVAILABLE", false, null, "10"));
        assertThat(codeOf(List.of(piece(A, "6"), piece(B, "4")), "10", m, 30)).isEqualTo("NONE");
    }

    @Test void theTotalMustEqualWhatTheLineShips() {
        Map<UUID, Option> m = map(opt(A, "AVAILABLE", false, null, "20"));
        assertThat(codeOf(List.of(piece(A, "9")), "10", m, null)).isEqualTo("MANUAL_TOTAL");
        assertThat(codeOf(List.of(piece(A, "11")), "10", m, null)).isEqualTo("MANUAL_TOTAL");
    }

    @Test void moreThanIsFreeIsRefused() {
        Map<UUID, Option> m = map(opt(A, "AVAILABLE", false, null, "5"));
        assertThat(codeOf(List.of(piece(A, "10")), "10", m, null)).isEqualTo("MANUAL_INSUFFICIENT");
    }

    @Test void blockedExpiredShortDatedAndHeldStockIsRefused() {
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "AVAILABLE", true, null, "5")), null)).isEqualTo("MANUAL_LOT_BLOCKED");
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "AVAILABLE", false, TODAY.minusDays(1), "5")), null)).isEqualTo("MANUAL_LOT_EXPIRED");
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "AVAILABLE", false, TODAY.plusDays(10), "5")), 30)).isEqualTo("MANUAL_SHELF_LIFE");
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "QUARANTINE", false, null, "5")), null)).isEqualTo("MANUAL_NOT_AVAILABLE");
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "AVAILABLE", false, null, "0")), null)).isEqualTo("MANUAL_INSUFFICIENT");
    }

    @Test void expiringTodayIsStillSellableWhenNoShelfLifeIsRequired() {
        assertThat(codeOf(List.of(piece(A, "1")), "1", map(opt(A, "AVAILABLE", false, TODAY, "5")), null)).isEqualTo("NONE");
    }

    @Test void badPiecesAreRefused() {
        Map<UUID, Option> m = map(opt(A, "AVAILABLE", false, null, "20"));
        assertThat(codeOf(List.of(), "1", m, null)).isEqualTo("MANUAL_EMPTY");
        assertThat(codeOf(List.of(piece(A, "0")), "1", m, null)).isEqualTo("MANUAL_QTY");
        assertThat(codeOf(List.of(piece(A, "-1")), "1", m, null)).isEqualTo("MANUAL_QTY");
        assertThat(codeOf(List.of(piece(A, "1.0001")), "1.0001", m, null)).isEqualTo("MANUAL_QTY");
        assertThat(codeOf(List.of(piece(A, "1"), piece(A, "1")), "2", m, null)).isEqualTo("MANUAL_DUPLICATE");
        assertThat(codeOf(List.of(piece(B, "1")), "1", m, null)).isEqualTo("MANUAL_UNKNOWN_POSITION");
    }

    @Test void aReasonIsRequiredAndBounded() {
        assertThat(code(() -> WhseManualAllocationRules.checkReason(null))).isEqualTo("MANUAL_REASON");
        assertThat(code(() -> WhseManualAllocationRules.checkReason("  ab "))).isEqualTo("MANUAL_REASON");
        assertThat(code(() -> WhseManualAllocationRules.checkReason("x".repeat(301)))).isEqualTo("MANUAL_REASON");
        assertThat(code(() -> WhseManualAllocationRules.checkReason("customer asked for this lot"))).isEqualTo("NONE");
    }

    // ── wiring (reads the source) ──

    private static final String BASE = "src/main/java/za/co/handyflow/platform/warehousing/";

    private static String code(String file) throws IOException {
        return Files.readString(Path.of(BASE + file)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void theServiceChangesStockOnlyThroughTheInventoryService() throws IOException {
        String s = code("application/internal/WhseManualAllocationService.java");
        assertThat(s.contains("inventoryService.allocateById(")).isTrue();
        assertThat(s.contains("inventoryService.deallocateById(")).isTrue();
        assertThat(s.contains("UPDATE whse_inventory")).isFalse();
        assertThat(s.contains("whse_stock_movements")).isFalse();
        assertThat(s.contains("DELETE")).isFalse();
    }

    @Test void theServiceOnlyActsWhilePickingAndBeforePickingStarts() throws IOException {
        String s = code("application/internal/WhseManualAllocationService.java");
        assertThat(s.contains("\"PICKING\".equals(line.orderStatus())")).isTrue();
        assertThat(s.contains("'IN_PROGRESS','DONE','SHORT'")).isTrue();
        assertThat(s.contains("line.qtyPicked().signum() > 0")).isTrue();
        assertThat(s.contains("line.serial()")).isTrue();
        assertThat(s.contains("taskService.cancelPickTasks(")).isTrue();
        assertThat(s.contains("taskService.createPickTasks(")).isTrue();
        assertThat(s.contains("WHSE_MANUAL_ALLOCATION")).isTrue();
        assertThat(s.contains("tenant_id = ?")).isTrue();
    }

    @Test void theCheckRunsBeforeAnyStockMoves() throws IOException {
        String s = code("application/internal/WhseManualAllocationService.java");
        int check = s.indexOf("WhseManualAllocationRules.check(pieces");
        assertThat(check > 0).isTrue();
        assertThat(check < s.indexOf("inventoryService.deallocateById(")).isTrue();
        assertThat(check < s.indexOf("inventoryService.allocateById(")).isTrue();
        assertThat(s.indexOf("checkReason(reason)") < s.indexOf("inventoryService.deallocateById(")).isTrue();
    }

    @Test void theEndpointsAcceptTheNewRightNextToTheOldOnes() throws IOException {
        String c = code("api/WhseManualAllocationController.java");
        assertThat(c.contains("CHOOSE = \"hasAnyAuthority('WAREHOUSING_ALLOCATE_MANUAL','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("@PreAuthorize(CHOOSE)")).isTrue();
        assertThat(c.contains("@PreAuthorize(READ)")).isTrue();
        assertThat(c.contains("/manual-allocation")).isTrue();
        assertThat(c.contains("/allocation-options")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1483__warehousing_allocate_manual_right.sql"));
        assertThat(m.contains("'WAREHOUSING_ALLOCATE_MANUAL'")).isTrue();
        assertThat(m.contains("'WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN'")).isTrue();
        assertThat(m.contains("ON CONFLICT")).isTrue();
    }
}
