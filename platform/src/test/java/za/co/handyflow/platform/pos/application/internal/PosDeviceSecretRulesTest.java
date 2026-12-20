package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosDeviceSecretRulesTest {
    @Test
    void aTillWithoutASecretYetIsLetThrough() {
        assertThat(PosDeviceSecretRules.matches(null, null)).isTrue();
        assertThat(PosDeviceSecretRules.matches("", "anything")).isTrue();
    }

    @Test
    void aTillWithASecretMustSendIt() {
        String secret = PosDeviceSecretRules.newSecret();
        String stored = PosDeviceSecretRules.hash(secret);
        assertThat(PosDeviceSecretRules.matches(stored, secret)).isTrue();
        assertThat(PosDeviceSecretRules.matches(stored, " " + secret + " ")).isTrue();
        assertThat(PosDeviceSecretRules.matches(stored, null)).isFalse();
        assertThat(PosDeviceSecretRules.matches(stored, "")).isFalse();
        assertThat(PosDeviceSecretRules.matches(stored, secret + "x")).isFalse();
        assertThat(PosDeviceSecretRules.matches(stored, "x".repeat(500))).isFalse();
    }

    @Test
    void secretsAreLongRandomAndNeverStoredInClear() {
        String a = PosDeviceSecretRules.newSecret(), b = PosDeviceSecretRules.newSecret();
        assertThat(a).startsWith("pds_").hasSizeGreaterThan(40).isNotEqualTo(b);
        assertThat(PosDeviceSecretRules.hash(a)).hasSize(64).doesNotContain(a);
    }
}
