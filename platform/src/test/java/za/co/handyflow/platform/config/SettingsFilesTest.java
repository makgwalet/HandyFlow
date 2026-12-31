package za.co.handyflow.platform.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The same name twice in one block of a settings file stops the server at the start; here it stops the build instead. */
class SettingsFilesTest {

    @Test void noSettingIsWrittenTwice() throws IOException {
        List<Path> files;
        try (var found = Files.list(Path.of("src/main/resources"))) {
            files = found.filter(f -> f.getFileName().toString().matches("application.*\\.ya?ml")).toList();
        }
        assertFalse(files.isEmpty());
        for (Path f : files) {
            LoaderOptions strict = new LoaderOptions();
            strict.setAllowDuplicateKeys(false);
            try (Reader in = Files.newBufferedReader(f)) {
                assertDoesNotThrow(() -> new Yaml(strict).loadAll(in).forEach(document -> { }), f.toString());
            }
        }
    }
}
