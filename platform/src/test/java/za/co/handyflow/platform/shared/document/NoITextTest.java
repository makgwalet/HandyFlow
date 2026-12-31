package za.co.handyflow.platform.shared.document;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** iText is AGPL and may not come back: no import, no dependency, and the build rule that refuses it stays. */
class NoITextTest {

    @Test void noClassImportsIt() throws IOException {
        try (var files = Files.walk(Path.of("src"))) {
            assertEquals(java.util.List.of(), files.filter(f -> f.toString().endsWith(".java")).filter(NoITextTest::imports).map(Path::toString).toList());
        }
    }

    @Test void theBuildRefusesIt() throws IOException {
        String pom = Files.readString(Path.of("pom.xml"));
        assertFalse(pom.contains("<groupId>com.itextpdf</groupId>"));
        assertTrue(pom.contains("<bannedDependencies>") && pom.contains("<exclude>com.itextpdf</exclude>") && pom.contains("<searchTransitive>true</searchTransitive>"));
    }

    private static boolean imports(Path f) {
        try { return Files.readAllLines(f).stream().anyMatch(l -> l.startsWith("import") && l.contains("com.itextpdf")); }
        catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }
}
