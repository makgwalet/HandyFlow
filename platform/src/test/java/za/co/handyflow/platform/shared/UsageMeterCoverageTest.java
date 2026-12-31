package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** A module with a price for one more unit is counted, by itself and in its own package. Without that its extra units could never be charged. */
class UsageMeterCoverageTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern KEY = Pattern.compile("super\\(jdbc, \"([a-z_-]+)\"");
    /** A line of the price list in V1545: ('accountant', 'ENTRY', 499, 'client', 20, 20) */
    private static final Pattern PRICED = Pattern.compile("\\('([a-z-]+)',\\s*'(?:ENTRY|GROWTH|BUSINESS|SOLO|TEAM|PROFESSIONAL)',\\s*[0-9.]+");

    @Test @DisplayName("Every module priced by the unit has exactly one meter")
    void everyModulePricedByTheUnitIsCounted() throws IOException {
        Set<String> counted = new TreeSet<>(), priced = new TreeSet<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path f : files.filter(p -> p.toString().endsWith("UsageMeter.java") && !p.toString().contains("shared")).toList()) {
                Matcher m = KEY.matcher(Files.readString(f));
                assertTrue(m.find(), "no module in " + f);
                assertTrue(counted.add(m.group(1)), "two meters for " + m.group(1));
            }
        }
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            Matcher m = PRICED.matcher(Files.readString(files.filter(p -> p.getFileName().toString().startsWith("V1545__")).findFirst().orElseThrow()));
            while (m.find()) priced.add(m.group(1));
        }
        assertEquals(10, priced.size(), priced.toString());
        assertEquals(priced, counted);
    }
}
