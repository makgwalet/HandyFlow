package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: no two Spring components may share a bean name (the application refuses to start otherwise). A bean named by default takes its class name, so a second EngagementService in another module clashes. */
class BeanNamesAreUniqueTest {

    private static final Path ROOT = Path.of("src/main/java");
    private static final Pattern STEREOTYPE = Pattern.compile("(?m)^@(Service|RestController|Controller|Component|Repository)(?:\\(\\s*\"(\\w+)\"\\s*\\))?\\s*$");
    private static final Pattern CLASS = Pattern.compile("(?m)^public\\s+(?:final\\s+|abstract\\s+)?class\\s+(\\w+)");

    @Test void noTwoComponentsShareABeanName() throws Exception {
        Map<String, List<String>> names = new TreeMap<>();
        int scanned = 0;
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String src = Files.readString(p);
                Matcher s = STEREOTYPE.matcher(src);
                Matcher c = CLASS.matcher(src);
                if (!s.find() || !c.find()) continue;
                scanned++;
                String name = s.group(2) != null ? s.group(2) : Character.toLowerCase(c.group(1).charAt(0)) + c.group(1).substring(1);
                names.computeIfAbsent(name, k -> new ArrayList<>()).add(ROOT.relativize(p).toString());
            }
        }
        assertTrue(scanned > 100, "expected to scan the components, scanned " + scanned);
        List<String> clashes = new ArrayList<>();
        names.forEach((k, v) -> { if (v.size() > 1) clashes.add(k + " -> " + v); });
        assertTrue(clashes.isEmpty(), "bean name clashes: " + clashes);
    }
}
