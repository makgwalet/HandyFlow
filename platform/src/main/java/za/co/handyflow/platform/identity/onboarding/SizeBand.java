package za.co.handyflow.platform.identity.onboarding;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The answer to "How many people work here?", and which of the four journeys follows from it. */
public enum SizeBand {
    ONE("1", Journey.SOLE_OWNER), TO_10("2-10", Journey.SMALL), TO_50("11-50", Journey.MEDIUM), TO_250("51-250", Journey.MEDIUM), OVER_250("250+", Journey.ENTERPRISE);

    public enum Journey { SOLE_OWNER, SMALL, MEDIUM, ENTERPRISE }

    private final String code;
    private final Journey journey;

    SizeBand(String code, Journey journey) { this.code = code; this.journey = journey; }

    public String code() { return code; }

    public Journey journey() { return journey; }

    public static Optional<SizeBand> of(String code) { return Arrays.stream(values()).filter(b -> b.code.equals(code)).findFirst(); }

    public static List<String> codes() { return Arrays.stream(values()).map(SizeBand::code).toList(); }
}
