package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every sale, refund and session lookup must go through one resolver, or one path will attach to the wrong till's session
 * (design: POS_TILLS_DESIGN.md, section 11). This reads the source so a new direct call fails the build.
 */
class PosSessionLookupGuardTest {

    @Test
    void onlyTheResolverCallsFindOpenSession() throws Exception {
        Path p = Path.of("src/main/java/za/co/handyflow/platform/pos/application/internal/PosService.java");
        if (!Files.exists(p)) p = Path.of("platform").resolve(p);
        String src = Files.readString(p);
        long calls = src.lines()
                .filter(l -> !l.trim().startsWith("*") && !l.trim().startsWith("//"))
                .filter(l -> l.contains("cashSessionRepo.findOpenSession("))
                .count();
        assertThat(calls).as("direct findOpenSession calls in PosService").isEqualTo(1);
    }
}
