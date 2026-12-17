package za.co.handyflow.platform.pos.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosCardTest {

    private final TenantId tenant = TenantId.generate();

    @Test void aNewCardHoldsOnlyTheHashAndLastFourAndIsNotYetActive() {
        PosCard c = PosCard.create(tenant, "GIFT_CARD", "h".repeat(64), "4T8B", new BigDecimal("100.00"), null, UUID.randomUUID(), null, null, UUID.randomUUID(), "Till 1");
        assertThat(c.getCodeHash()).hasSize(64);
        assertThat(c.getLastFour()).isEqualTo("4T8B");
        assertThat(c.getFaceValue()).isEqualByComparingTo("100");
        assertThat(c.getIssuedAt()).isNotNull();
        assertThat(c.getActivatedAt()).isNull();      // status, balance and lookup state are set by the database default and guarded queries
        assertThat(c.getCancelledAt()).isNull();
    }

    @Test void anEntryKeepsItsKeyAndSign() {
        UUID card = UUID.randomUUID();
        PosCardEntry e = PosCardEntry.create(tenant, card, "REDEEM", new BigDecimal("-25.00"), UUID.randomUUID(), null, UUID.randomUUID(), "Till 1", null, "REDEEM:x:" + card);
        assertThat(e.getAmount()).isEqualByComparingTo("-25");
        assertThat(e.getIdempotencyKey()).startsWith("REDEEM:");
        assertThat(e.getCreatedAt()).isBeforeOrEqualTo(Instant.now());
    }
}
