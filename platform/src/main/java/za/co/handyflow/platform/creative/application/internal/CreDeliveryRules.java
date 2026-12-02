package za.co.handyflow.platform.creative.application.internal;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

/** Rules for delivery packages: how long a link lives, whether it still works, and the link token. Pure apart from the random token. */
public final class CreDeliveryRules {

    private CreDeliveryRules() {}

    public static final int DEFAULT_DAYS = 14;
    public static final int MIN_DAYS = 1;
    public static final int MAX_DAYS = 90;
    public static final int MAX_ITEMS = 50;

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Days until the link expires: 14 when none is given, otherwise 1 to 90. Null when the number is out of range. */
    public static Integer days(Integer requested) {
        if (requested == null) return DEFAULT_DAYS;
        return requested >= MIN_DAYS && requested <= MAX_DAYS ? requested : null;
    }

    public static Instant expiry(Instant from, int days) {
        return from.plus(Duration.ofDays(days));
    }

    /** ACTIVE, EXPIRED or REVOKED. A withdrawn link stays REVOKED even after its expiry date. */
    public static String state(Instant expiresAt, Instant revokedAt, Instant now) {
        if (revokedAt != null) return "REVOKED";
        return expiresAt.isAfter(now) ? "ACTIVE" : "EXPIRED";
    }

    /** 64 hex characters from 256 random bits. */
    public static String newToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }
}
