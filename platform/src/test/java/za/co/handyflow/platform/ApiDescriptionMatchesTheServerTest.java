package za.co.handyflow.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The web is checked against a description that tools/api/ApiDescription.java reads from the source, which takes seconds and needs no database. This starts the application and compares
 * the description with the addresses it really has.
 */
@SpringBootTest
class ApiDescriptionMatchesTheServerTest {

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test @DisplayName("The description has every address of the running server, and no other")
    void same(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("openapi.json");
        Process made = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "../tools/api/ApiDescription.java", "src/main/java", file.toString())
                .redirectErrorStream(true).redirectOutput(folder.resolve("out.txt").toFile()).start();
        assertEquals(0, made.waitFor(), () -> { try { return java.nio.file.Files.readString(folder.resolve("out.txt")); } catch (java.io.IOException e) { return e.toString(); } });

        Set<String> described = new TreeSet<>(), real = new TreeSet<>();
        new ObjectMapper().readTree(file.toFile()).get("paths").properties().forEach(p -> p.getValue().fieldNames().forEachRemaining(verb -> described.add(verb.toUpperCase() + " " + p.getKey())));
        mappings.getHandlerMethods().forEach((info, method) -> {
            if (!method.getBeanType().getPackageName().startsWith("za.co.handyflow")) return;   // the error page, the API browser
            for (String path : info.getPatternValues()) for (var verb : info.getMethodsCondition().getMethods()) real.add(verb + " " + plain(path));
        });

        Set<String> missing = new TreeSet<>(real), extra = new TreeSet<>(described);
        missing.removeAll(described);
        extra.removeAll(real);
        extra.removeIf(a -> a.contains(" /api/v1/dev/"));   // only there when a developer switches them on
        assertEquals("missing [], extra []", "missing " + missing + ", extra " + extra);
    }

    /** "/x/{id:\\d+}/" and "/x/{id}" are one address. */
    private static String plain(String path) {
        String p = path.replaceAll("\\{(\\w+):[^/]*\\}", "{$1}");
        return p.length() > 1 && p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }
}
