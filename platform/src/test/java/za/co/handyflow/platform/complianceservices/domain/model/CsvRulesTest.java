package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class CsvRulesTest {
    @Test
    @DisplayName("a cell that starts like a formula is made harmless")
    void formulas() {
        for (String s : new String[] {"=HYPERLINK(\"http://x\")", "+1+1", "-2+3", "@SUM(A1)", "\tcmd"}) assertThat(CsvRules.cell(s)).as(s).startsWith("'").doesNotStartWith("=");
        assertThat(CsvRules.cell("=1")).isEqualTo("'=1");
    }

    @Test
    @DisplayName("a plain negative number (days late) stays a number")
    void negativeNumber() {
        assertThat(CsvRules.cell("-3")).isEqualTo("-3");
    }

    @Test
    @DisplayName("commas, quotes and new lines are kept inside one cell")
    void quoting() {
        assertThat(CsvRules.cell("Smith, Jones & Co")).isEqualTo("\"Smith, Jones & Co\"");
        assertThat(CsvRules.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvRules.cell("a\r\nb")).isEqualTo("a  b");
        assertThat(CsvRules.cell(null)).isEmpty();
        assertThat(CsvRules.cell("Zeta (Pty) Ltd")).isEqualTo("Zeta (Pty) Ltd");
    }

    @Test
    @DisplayName("a row ends with a Windows line break and keeps empty cells")
    void row() {
        assertThat(CsvRules.row(Arrays.asList("a", null, "c"))).isEqualTo("a,,c\r\n");
    }
}
