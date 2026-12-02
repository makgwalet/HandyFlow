package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreDeliveryRulesTest {

    @Test @DisplayName("days default to 14 and must be 1 to 90")
    void days() {
        assertThat(CreDeliveryRules.days(null)).isEqualTo(14);
        assertThat(CreDeliveryRules.days(1)).isEqualTo(1);
        assertThat(CreDeliveryRules.days(90)).isEqualTo(90);
        assertThat(CreDeliveryRules.days(0)).isNull();
        assertThat(CreDeliveryRules.days(91)).isNull();
        assertThat(CreDeliveryRules.days(-5)).isNull();
    }

    @Test @DisplayName("expiry is the start plus the days")
    void expiry() {
        Instant t = Instant.parse("2026-12-02T08:00:00Z");
        assertThat(CreDeliveryRules.expiry(t, 14)).isEqualTo(t.plus(Duration.ofDays(14)));
    }

    @Test @DisplayName("state: active until expiry, expired after, revoked always wins")
    void state() {
        Instant now = Instant.parse("2026-12-02T08:00:00Z");
        assertThat(CreDeliveryRules.state(now.plusSeconds(1), null, now)).isEqualTo("ACTIVE");
        assertThat(CreDeliveryRules.state(now, null, now)).isEqualTo("EXPIRED");
        assertThat(CreDeliveryRules.state(now.minusSeconds(1), null, now)).isEqualTo("EXPIRED");
        assertThat(CreDeliveryRules.state(now.plusSeconds(99), now.minusSeconds(5), now)).isEqualTo("REVOKED");
        assertThat(CreDeliveryRules.state(now.minusSeconds(99), now.minusSeconds(5), now)).isEqualTo("REVOKED");
    }

    @Test @DisplayName("tokens are 64 hex characters and do not repeat")
    void token() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String t = CreDeliveryRules.newToken();
            assertThat(t).matches("[0-9a-f]{64}");
            seen.add(t);
        }
        assertThat(seen).hasSize(200);
    }
}
