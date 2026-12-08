package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Everything that deletes or reopens audit records of an engagement must stop under a legal hold. A new such route is noticed here. */
class LegalHoldCoverageTest {
    private static final Path APP = Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal");

    private static String method(String file, String signature) throws IOException {
        String s = Files.readString(APP.resolve(file));
        int i = s.indexOf(signature);
        assertTrue(i > 0, signature);
        int end = s.indexOf("\n    @", i);
        return s.substring(i, end < 0 ? s.length() : end);
    }

    @Test
    void deletingAWorkpaperFileIsHeld() throws IOException { assertTrue(method("InternalAuditService.java", "deleteWorkpaperFile(").contains("retention.requireNotHeld(")); }

    @Test
    void reopeningALockedReportIsHeld() throws IOException { assertTrue(method("InternalAuditService.java", "ReportSignOffStatusResponse amendReport(").contains("retention.requireNotHeld(")); }

    @Test
    void removingAWorkpaperLinkIsHeld() throws IOException { assertTrue(method("WorkpaperReviewService.java", "public void unlink(").contains("retention.requireNotHeld(")); }
}
