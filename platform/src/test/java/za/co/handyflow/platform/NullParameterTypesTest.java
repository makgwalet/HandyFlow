package za.co.handyflow.platform;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PostgreSQL cannot tell what type a bare {@code ? IS NULL} is when the value passed is null, and the request fails with
 * "could not determine data type of parameter". Write {@code ?::uuid IS NULL}, {@code ?::text IS NULL} or {@code ?::int IS NULL} instead.
 * (The Warehousing dispatch list failed this way on 26 Dec 2026 when no status was chosen.)
 */
class NullParameterTypesTest {

    private static final Pattern BARE = Pattern.compile("\\?\\s+IS\\s+(NOT\\s+)?NULL", Pattern.CASE_INSENSITIVE);

    @Test
    void noSqlAsksWhetherAnUntypedParameterIsNull() throws Exception {
        Path base = Files.isDirectory(Path.of("src/main/java")) ? Path.of("src/main/java") : Path.of("platform/src/main/java");
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(base)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                var m = BARE.matcher(s);
                while (m.find()) bad.add(f.getFileName() + ":" + (s.substring(0, m.start()).split("\n", -1).length));
            }
        }
        assertTrue(bad.isEmpty(), "Add a cast such as ?::uuid before IS NULL in: " + bad);
    }
}
