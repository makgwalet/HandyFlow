package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spring names a bean after its class unless told otherwise, so two services called the same in different modules stop
 * the app starting. Reads the source (no Spring context): no two top-level beans may share a name.
 */
class BeanNameClashTest {

    private static final Path ROOT = Path.of("src/main/java");
    private static final Pattern BEAN = Pattern.compile(
            "(?m)^@(Service|Component|RestController|Controller|Repository|Configuration)(?:\\(\\s*(?:value\\s*=\\s*)?\"([^\"]+)\"\\s*\\))?\\s*$"
                    + "(?:\\s*^@[^\\n]*$)*\\s*^public\\s+(?:final\\s+|abstract\\s+)*class\\s+(\\w+)");

    @Test
    void noTwoBeansShareAName() throws IOException {
        Map<String, List<Path>> byName = new TreeMap<>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = BEAN.matcher(Files.readString(f));
                if (!m.find()) continue;
                String cls = m.group(3);
                String name = m.group(2) != null ? m.group(2) : Character.toLowerCase(cls.charAt(0)) + cls.substring(1);
                byName.computeIfAbsent(name, k -> new ArrayList<>()).add(f);
            }
        }
        List<String> clashes = new ArrayList<>();
        byName.forEach((name, paths) -> { if (paths.size() > 1) clashes.add(name + " -> " + paths); });
        assertTrue(clashes.isEmpty(), "Bean name clashes (give one an explicit name): " + clashes);
    }
}
