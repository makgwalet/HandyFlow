package za.co.handyflow.platform.accounting.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** A text block drops the space before its closing quotes, which glued "AND" onto the next word ("ANDe.status"). */
class LedgerAggregatesSqlTest {
    @Test void noQueryEndsAWordRightBeforeTheCountedFilter() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/application/internal/LedgerAggregates.java"));
        assertFalse(s.contains("AND \"\"\" + COUNTED"), "a plain space before the closing quotes is stripped by the text block");
        assertEquals(4, s.split("AND\\\\s\"\"\" \\+ COUNTED", -1).length - 1);
    }
}
