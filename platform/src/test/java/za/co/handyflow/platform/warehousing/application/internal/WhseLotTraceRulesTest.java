package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Movement;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Position;
import za.co.handyflow.platform.warehousing.application.internal.WhseLotTraceRules.Summary;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WhseLotTraceRulesTest {

    private static Movement mv(String type, String qty) {
        return new Movement(Instant.now(), type, new BigDecimal(qty), "AVAILABLE", "REF", UUID.randomUUID(), "R-1", UUID.randomUUID(), "A-01", UUID.randomUUID());
    }

    private static Position pos(String onHand, String allocated) {
        return new Position(UUID.randomUUID(), UUID.randomUUID(), "A-01", "AVAILABLE", new BigDecimal(onHand), new BigDecimal(allocated));
    }

    private static boolean eq(BigDecimal a, String b) { return a.compareTo(new BigDecimal(b)) == 0; }

    @Test
    void splitsReceivedReturnedShippedAndOther() {
        Summary s = WhseLotTraceRules.summarise(List.of(mv("RECEIPT", "100"), mv("PICK", "-30"), mv("PICK", "-20"), mv("RETURN", "5"),
                mv("DAMAGE", "-2"), mv("FOUND", "1")), List.of(pos("54", "10")));
        assertThat(eq(s.received(), "100")).isTrue();
        assertThat(eq(s.returnedIn(), "5")).isTrue();
        assertThat(eq(s.shipped(), "50")).isTrue();
        assertThat(eq(s.otherNet(), "-1")).isTrue();
        assertThat(eq(s.onHandNow(), "54")).isTrue();
        assertThat(eq(s.allocatedNow(), "10")).isTrue();
        assertThat(s.ledgerBalances()).isTrue();
    }

    @Test
    void aShipMovementCountsAsShippedToo() {
        Summary s = WhseLotTraceRules.summarise(List.of(mv("RECEIPT", "10"), mv("SHIP", "-4")), List.of(pos("6", "0")));
        assertThat(eq(s.shipped(), "4")).isTrue();
        assertThat(eq(s.otherNet(), "0")).isTrue();
    }

    @Test
    void flagsALedgerThatDoesNotMatchWhatIsOnHand() {
        Summary s = WhseLotTraceRules.summarise(List.of(mv("RECEIPT", "10")), List.of(pos("9", "0")));
        assertThat(s.ledgerBalances()).isFalse();
    }

    @Test
    void anEmptyLotBalancesAtZero() {
        Summary s = WhseLotTraceRules.summarise(List.of(), List.of());
        assertThat(s.ledgerBalances()).isTrue();
        assertThat(eq(s.received(), "0")).isTrue();
    }

    @Test
    void movesBetweenLocationsNetToZeroAndStayOutOfTheShippedFigure() {
        Summary s = WhseLotTraceRules.summarise(List.of(mv("RECEIPT", "10"), mv("TRANSFER", "-10"), mv("TRANSFER", "10")), List.of(pos("10", "0")));
        assertThat(eq(s.shipped(), "0")).isTrue();
        assertThat(s.ledgerBalances()).isTrue();
    }

    @Test
    void theEndpointIsReadOnlyAndNeedsTheReadRights() throws IOException {
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/api/WhseLotController.java"));
        int at = c.indexOf("@GetMapping(\"/lots/{id}/trace\")");
        assertThat(at > -1).isTrue();
        String head = c.substring(at, c.indexOf("public ResponseEntity", at));
        assertThat(head.contains("@PreAuthorize(READ)")).isTrue();
    }

    @Test
    void theTraceServiceOnlyReadsAndFiltersEveryQueryByTenant() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/application/internal/WhseLotTraceService.java"));
        assertThat(s.contains("@Transactional(readOnly = true)")).isTrue();
        assertThat(s.contains("jdbc.update")).isFalse();
        assertThat(s.contains("INSERT")).isFalse();
        assertThat(s.contains("DELETE")).isFalse();
        int queries = 0, at = 0;
        while ((at = s.indexOf("jdbc.query(", at)) > -1) { queries++; at++; }
        int tenantFilters = 0; at = 0;
        while ((at = s.indexOf(".tenant_id = ?", at)) > -1) { tenantFilters++; at++; }
        assertThat(queries).isEqualTo(4);
        assertThat(tenantFilters >= 4).isTrue();
    }
}
