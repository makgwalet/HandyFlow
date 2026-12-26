package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {

    /** The secret of the published RFC 6238 examples. */
    private static final String RFC = Totp.encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test void matchesThePublishedExamples() {
        assertThat(Totp.code(RFC, Instant.ofEpochSecond(59))).isEqualTo("287082");
        assertThat(Totp.code(RFC, Instant.ofEpochSecond(1111111109))).isEqualTo("081804");
        assertThat(Totp.code(RFC, Instant.ofEpochSecond(20000000000L))).isEqualTo("353130");
    }

    @Test void acceptsOneStepOfClockDriftAndNoMore() {
        Instant now = Instant.ofEpochSecond(1_800_000_000L);
        for (int s : new int[]{-30, 0, 30}) assertThat(Totp.matches(RFC, Totp.code(RFC, now.plusSeconds(s)), now)).isTrue();
        for (int s : new int[]{-60, 60}) assertThat(Totp.matches(RFC, Totp.code(RFC, now.plusSeconds(s)), now)).isFalse();
    }

    @Test void nothingMatchesWithoutASecretOrACode() {
        assertThat(Totp.matches(null, "000000", Instant.now())).isFalse();
        assertThat(Totp.matches("", "000000", Instant.now())).isFalse();
        assertThat(Totp.matches(RFC, null, Instant.now())).isFalse();
        assertThat(Totp.matches(RFC, "", Instant.now())).isFalse();
    }

    @Test void aNewSecretIsTwentyRandomBytes() {
        assertThat(Totp.decode(Totp.newSecret())).hasSize(20);
        assertThat(Totp.newSecret()).isNotEqualTo(Totp.newSecret());
    }
}
