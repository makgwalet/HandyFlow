package za.co.handyflow.platform;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two Spring beans with the same name, or two JPA entities with the same name, stop the whole application from starting, and Spring reports
 * only one pair per run. This reads every source file and names every clash in one go. Fix: give one of them an explicit name, for example
 * {@code @Service("hrRetentionService")}. The existing BeanNamesTest does the same for the Security module only.
 */
class BeanNamesAreUniqueAcrossTheApplicationTest {

    private static final Pattern STEREOTYPE = Pattern.compile("(?m)^\\s*@(?:[a-z]\\w*\\.)*(Service|Component|RestController|Controller|Repository|Configuration|Entity)\\b(\\(([^)]*)\\))?");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");
    private static final Pattern ENTITY_NAME = Pattern.compile("name\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern DATA_REPO = Pattern.compile("interface\\s+\\w+(<[^>]*>)?\\s+extends\\s+[\\w.]*Repository\\b");

    @Test
    void noTwoBeansOrEntitiesShareAName() throws Exception {
        Path base = null;
        for (String r : new String[]{"src/main/java", "platform/src/main/java"}) {
            Path p = Path.of(r, "za/co/handyflow/platform");
            if (Files.isDirectory(p)) { base = p; break; }
        }
        assertTrue(base != null, "no source directory");
        Map<String, List<String>> names = new TreeMap<>();
        try (Stream<Path> files = Files.walk(base)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                String cls = f.getFileName().toString().replace(".java", "");
                String dec = Character.toLowerCase(cls.charAt(0)) + cls.substring(1);
                String rel = base.relativize(f).toString().replace('\\', '/');
                Matcher m = STEREOTYPE.matcher(s);
                if (m.find()) {
                    String arg = m.group(3) == null ? "" : m.group(3);
                    if (m.group(1).equals("Entity")) {
                        Matcher n = ENTITY_NAME.matcher(arg);
                        names.computeIfAbsent("entity:" + (n.find() ? n.group(1) : cls), k -> new ArrayList<>()).add(rel);
                    } else {
                        Matcher n = QUOTED.matcher(arg);
                        names.computeIfAbsent("bean:" + (n.find() ? n.group(1) : dec), k -> new ArrayList<>()).add(rel);
                    }
                } else if (DATA_REPO.matcher(s).find()) {
                    names.computeIfAbsent("bean:" + dec, k -> new ArrayList<>()).add(rel);
                }
            }
        }
        List<String> clashes = new ArrayList<>();
        names.forEach((k, v) -> { if (v.size() > 1) clashes.add(k + " is used by " + v); });
        assertTrue(clashes.isEmpty(), "These names clash and the application will not start: " + clashes);
    }

    private static final Pattern CLASS_PATH = Pattern.compile("@RequestMapping\\(\\s*(?:value\\s*=\\s*|path\\s*=\\s*)?\"(/[^\"]*)\"");
    private static final Pattern METHOD_MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping\\(\\s*(?:value\\s*=\\s*|path\\s*=\\s*)?\"([^\"]*)\"([^)]*)\\)");

    /**
     * Two controllers that answer the same method and address stop the application from starting ("Ambiguous mapping"). Only literal paths are
     * compared, and an endpoint that names what it produces or consumes is left out, so this can miss a clash but should not invent one.
     */
    @Test
    void noTwoControllersAnswerTheSameAddress() throws Exception {
        Path base = Files.isDirectory(Path.of("src/main/java")) ? Path.of("src/main/java") : Path.of("platform/src/main/java");
        Map<String, List<String>> seen = new TreeMap<>();
        try (Stream<Path> files = Files.walk(base)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                if (!s.contains("@RestController") && !s.contains("@Controller")) continue;
                int cls = s.indexOf(" class ");
                if (cls < 0) continue;
                Matcher c = CLASS_PATH.matcher(s.substring(0, cls));
                if (!c.find()) continue;
                String prefix = c.group(1);
                Matcher m = METHOD_MAPPING.matcher(s);
                while (m.find()) {
                    if (m.group(3).contains("params") || m.group(3).contains("produces") || m.group(3).contains("consumes") || m.group(3).contains("headers")) continue;
                    String key = m.group(1) + " " + (prefix + "/" + m.group(2)).replaceAll("/+", "/").replaceAll("/$", "").replaceAll("\\{[^}/]+\\}", "{}");
                    seen.computeIfAbsent(key, k -> new ArrayList<>()).add(f.getFileName().toString());
                }
            }
        }
        List<String> clashes = new ArrayList<>();
        seen.forEach((k, v) -> { if (v.stream().distinct().count() > 1) clashes.add(k + " in " + v); });
        assertTrue(clashes.isEmpty(), "These addresses are answered by more than one controller: " + clashes);
    }
}
