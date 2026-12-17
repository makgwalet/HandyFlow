package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TasksCsvTest {

    @Test void plainTextIsLeftAlone() { assertEquals("Fix the gate", TasksCsv.text("Fix the gate")); }

    @Test void nullAndEmptyAreEmptyCells() {
        assertEquals("", TasksCsv.text(null));
        assertEquals("", TasksCsv.text(""));
        assertEquals("", TasksCsv.plain(null));
    }

    @Test void formulaStartsGetAnApostrophe() {
        assertEquals("'=HYPERLINK(\"x\")".replace("\"", "\"\""), TasksCsv.text("=HYPERLINK(\"x\")").replaceAll("^\"|\"$", ""));
        assertEquals("'+27821234567", TasksCsv.text("+27821234567"));
        assertEquals("'-1", TasksCsv.text("-1"));
        assertEquals("'@SUM(A1)", TasksCsv.text("@SUM(A1)"));
        assertEquals("'\tcmd", TasksCsv.text("\tcmd"));
    }

    @Test void leadingSpacesDoNotHideAFormula() { assertEquals("'  =1+1", TasksCsv.text("  =1+1")); }

    @Test void aFormulaInTheMiddleIsNotTouched() { assertEquals("a=b", TasksCsv.text("a=b")); }

    @Test void commasQuotesAndLineBreaksAreQuoted() {
        assertEquals("\"a,b\"", TasksCsv.text("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", TasksCsv.text("say \"hi\""));
        assertEquals("\"two\nlines\"", TasksCsv.text("two\nlines"));
    }

    @Test void aGuardedValueIsAlsoQuotedWhenItNeedsIt() { assertEquals("\"'=1,2\"", TasksCsv.text("=1,2")); }

    @Test void numbersAndDatesStayNumbers() {
        assertEquals("-1.5", TasksCsv.plain("-1.5"));
        assertEquals("2026-12-17", TasksCsv.plain("2026-12-17"));
    }

    private static String service() throws IOException {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"));
    }

    @Test void theTimesheetExportUsesTheRuleForEveryTextColumn() throws IOException {
        String s = service();
        int a = s.indexOf("public String exportBoardTimesheetCsv");
        String m = s.substring(a, s.indexOf("\n    }\n", a));
        assertTrue(m.contains("TasksCsv.text(log.getUserName())"));
        assertTrue(m.contains("TasksCsv.text(taskTitles.getOrDefault("));
        assertTrue(m.contains("TasksCsv.text(log.getDescription())"));
        assertFalse(m.contains("csvCell("), "no unguarded cell helper left");
        assertFalse(s.contains("private String csvCell"));
    }
}
