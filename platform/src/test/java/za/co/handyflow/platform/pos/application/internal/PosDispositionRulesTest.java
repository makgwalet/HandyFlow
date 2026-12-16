package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosDispositionRules.Choice;
import za.co.handyflow.platform.pos.application.internal.PosDispositionRules.Disposition;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosDispositionRulesTest {

    @Test void nothingMeansResellableAsBefore() {
        assertThat(PosDispositionRules.parse(null)).isEqualTo(Disposition.RESELLABLE);
        assertThat(PosDispositionRules.parse("  ")).isEqualTo(Disposition.RESELLABLE);
        assertThat(PosDispositionRules.parse("damaged")).isEqualTo(Disposition.DAMAGED);
        assertThat(PosDispositionRules.parse(" Resellable ")).isEqualTo(Disposition.RESELLABLE);
    }

    @Test void anythingElseIsRefused() {
        assertThatThrownBy(() -> PosDispositionRules.parse("BROKEN")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("RESELLABLE");
    }

    @Test void oneItemCannotBeBothInOneRefund() {
        UUID x = UUID.randomUUID(), y = UUID.randomUUID();
        assertThat(PosDispositionRules.conflict(List.of(new Choice(x, Disposition.DAMAGED), new Choice(y, Disposition.RESELLABLE)), i -> "n")).isNull();
        assertThat(PosDispositionRules.conflict(List.of(new Choice(x, Disposition.DAMAGED), new Choice(x, Disposition.DAMAGED)), i -> "n")).isNull();
        assertThat(PosDispositionRules.conflict(List.of(new Choice(x, Disposition.DAMAGED), new Choice(x, Disposition.RESELLABLE)), i -> "Widget"))
                .contains("'Widget'");
    }

    @Test void openItemsAreNotHeldToIt() {
        assertThat(PosDispositionRules.conflict(List.of(new Choice(null, Disposition.DAMAGED), new Choice(null, Disposition.RESELLABLE)), i -> "n")).isNull();
    }
}
