package za.co.handyflow.platform.fuel.application.internal;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Times shown to people in Fuel messages: South African time, not a raw UTC timestamp. */
public final class FuelTimeFormat {
    private static final DateTimeFormatter F = DateTimeFormatter.ofPattern("EEE d MMM yyyy 'at' HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.of("Africa/Johannesburg"));

    private FuelTimeFormat() {}

    /** For example "Wed 2 Dec 2026 at 07:00". Null gives "an unknown time". */
    public static String local(Instant t) {
        return t == null ? "an unknown time" : F.format(t);
    }
}
