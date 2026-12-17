package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosUntypedItemsRules.Known;
import za.co.handyflow.platform.pos.application.internal.PosUntypedItemsRules.Kind;
import za.co.handyflow.platform.pos.application.internal.PosUntypedItemsRules.Sold;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosUntypedItemsRulesTest {

    private static Sold sold(UUID id, String qty) { return new Sold(id, new BigDecimal(qty), Instant.parse("2026-12-01T10:00:00Z")); }

    @Test void blankAndNullTypesAreUntyped() {
        assertThat(PosUntypedItemsRules.untyped(null)).isTrue();
        assertThat(PosUntypedItemsRules.untyped("  ")).isTrue();
        assertThat(PosUntypedItemsRules.untyped("PRODUCT")).isFalse();
        assertThat(PosUntypedItemsRules.untyped("SERVICE")).isFalse();
    }

    @Test void onlyUntypedAndMissingItemsAreListedBiggestFirst() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID();
        var lines = PosUntypedItemsRules.build(
                List.of(sold(a, "3"), sold(b, "10"), sold(c, "1"), sold(d, "5")),
                Map.of(a, new Known(a, "Mug", "M1", null), b, new Known(b, "Cleaning", "S1", "SERVICE"),
                        c, new Known(c, "Bag", "B1", " ")));
        assertThat(lines).extracting(PosUntypedItemsRules.Line::itemId).containsExactly(d, a, c);
        assertThat(lines.get(0).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(lines.get(1).kind()).isEqualTo(Kind.NO_TYPE);
        assertThat(lines.get(1).name()).isEqualTo("Mug");
    }

    @Test void nothingSoldGivesNothing() {
        assertThat(PosUntypedItemsRules.build(List.of(), Map.of())).isEmpty();
    }
}
