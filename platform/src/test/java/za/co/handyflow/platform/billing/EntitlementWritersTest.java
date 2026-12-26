package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Reads the source: every place that changes access clears the cache, and nothing decides access from the old records. */
class EntitlementWritersTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern WRITES = Pattern.compile("(?i)(INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+(tenant_modules|subscriptions|tenant_module_subscriptions|module_catalogue)\\b"
            + "|UPDATE\\s+tenants\\s+SET\\s+(status|usage_tier)");
    private static final Pattern OLD_SOURCES = Pattern.compile("(?i)plan_modules|includesModule\\(|getFeatureValue\\(|hasFeature\\(|ModuleSubscriptionRepository");

    private static List<Path> sources() throws IOException {
        try (Stream<Path> s = Files.walk(ROOT)) { return s.filter(p -> p.toString().endsWith(".java") && !p.toString().endsWith("Test.java")).toList(); }
    }

    @Test @DisplayName("Every class that writes access with SQL calls EntitlementChanges")
    void writersClearTheCache() throws IOException {
        Set<String> silent = new TreeSet<>();
        for (Path p : sources()) {
            String s = Files.readString(p);
            if (WRITES.matcher(s).find() && !s.contains("EntitlementChanges.")) silent.add(ROOT.relativize(p).toString());
        }
        assertEquals(Set.of(), silent);
    }

    @Test @DisplayName("Plan features, plan_modules and module_subscriptions are not read for access any more")
    void oldSourcesAreNotRead() throws IOException {
        // Where the old records are defined, and the entitlement reader's own explanation.
        Set<String> allowed = Set.of("Plan.java", "ModuleSubscriptionRepository.java", "EntitlementReader.java", "EntitlementFacts.java");
        Set<String> readers = new TreeSet<>();
        for (Path p : sources()) {
            if (OLD_SOURCES.matcher(Files.readString(p)).find() && !allowed.contains(p.getFileName().toString())) readers.add(ROOT.relativize(p).toString());
        }
        assertEquals(Set.of(), readers);
    }
}
