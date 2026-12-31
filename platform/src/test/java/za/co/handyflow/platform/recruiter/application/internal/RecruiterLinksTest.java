package za.co.handyflow.platform.recruiter.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The address in emails comes from app.frontend.url. With a fixed one a test server sent applicants to production. */
class RecruiterLinksTest {

    @Test void noFixedAddressInTheModule() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/za/co/handyflow/platform/recruiter"))) {
            List<String> fixed = files.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try { return Files.readString(p).contains("app.handyflow.co.za"); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            }).map(p -> p.getFileName().toString()).toList();
            assertEquals(List.of(), fixed);
        }
    }
}
