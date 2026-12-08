package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FineTest {

    private static Fine fine() {
        return Fine.capture(TenantId.of(UUID.randomUUID()), UUID.randomUUID(), "CA123456", null, null, "NONE", " N-100 ", "RTIA", true, " Speeding ",
                Instant.parse("2026-10-01T10:00:00Z"), "N1", new BigDecimal("1000"), new BigDecimal("500"), LocalDate.of(2026, 10, 5), null, UUID.randomUUID());
    }

    @Test
    void capturesOpenAtTheInfringementNotice() {
        Fine f = fine();
        assertThat(f.getStatus()).isEqualTo(FineStatus.OPEN);
        assertThat(f.getStage()).isEqualTo(FineStage.INFRINGEMENT_NOTICE);
        assertThat(f.getNoticeNumber()).isEqualTo("N-100");
        assertThat(f.getOffence()).isEqualTo("Speeding");
    }

    @Test
    void nominatingMovesTheFineToTheDriverAndCanBeRefused() {
        Fine f = fine(); UUID d = UUID.randomUUID();
        f.nominate(d, "Thabo Mokoena", LocalDate.of(2026, 10, 10), "REF1");
        assertThat(f.getStatus()).isEqualTo(FineStatus.NOMINATED);
        assertThat(f.getDriverId()).isEqualTo(d);
        assertThat(f.getDriverSource()).isEqualTo("NOMINATED");
        f.reopen();
        assertThat(f.getStatus()).isEqualTo(FineStatus.OPEN);
    }

    @Test
    void paidAndCancelledAreFinal() {
        Fine f = fine();
        f.pay(LocalDate.of(2026, 10, 20), new BigDecimal("500"));
        assertThat(f.getStatus()).isEqualTo(FineStatus.PAID);
        assertThatThrownBy(() -> f.cancel("Mistake")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(f::reopen).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> f.assignDriver(UUID.randomUUID(), "X")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void stagesOnlyMoveForwardAndCarryTheLetterFee() {
        Fine f = fine();
        f.moveToStage(FineStage.COURTESY_LETTER, LocalDate.of(2026, 11, 20), new BigDecimal("100"));
        assertThat(f.getAdditionalFees()).isEqualByComparingTo("100");
        assertThatThrownBy(() -> f.moveToStage(FineStage.INFRINGEMENT_NOTICE, LocalDate.of(2026, 11, 21), null)).isInstanceOf(IllegalStateException.class);
        f.moveToStage(FineStage.ENFORCEMENT_ORDER, LocalDate.of(2026, 12, 25), new BigDecimal("200"));
        assertThat(f.getStage()).isEqualTo(FineStage.ENFORCEMENT_ORDER);
    }

    @Test
    void recoveryNeedsTheFineToBePaidFirstAndCannotExceedIt() {
        Fine f = fine(); f.setRecovery(true);
        assertThatThrownBy(() -> f.recordRecovered(new BigDecimal("100"), LocalDate.of(2026, 11, 1))).isInstanceOf(IllegalStateException.class);
        f.pay(LocalDate.of(2026, 10, 20), new BigDecimal("500"));
        assertThatThrownBy(() -> f.recordRecovered(new BigDecimal("600"), LocalDate.of(2026, 11, 1))).isInstanceOf(IllegalArgumentException.class);
        f.recordRecovered(new BigDecimal("500"), LocalDate.of(2026, 11, 1));
        assertThat(f.getRecoveredAmount()).isEqualByComparingTo("500");
        f.setRecovery(false);
        assertThat(f.getRecoveredAmount()).isNull();
    }

    @Test
    void statusMovesFollowTheTable() {
        assertThat(FineStatus.OPEN.next()).containsExactlyInAnyOrder(FineStatus.REPRESENTATION, FineStatus.NOMINATED, FineStatus.PAID, FineStatus.CANCELLED);
        assertThat(FineStatus.NOMINATED.next()).containsExactlyInAnyOrder(FineStatus.OPEN, FineStatus.CANCELLED);
        assertThat(FineStatus.PAID.next()).isEmpty();
        assertThat(FineStatus.REPRESENTATION.isLive()).isTrue();
        assertThat(FineStatus.NOMINATED.isLive()).isFalse();
    }
}
