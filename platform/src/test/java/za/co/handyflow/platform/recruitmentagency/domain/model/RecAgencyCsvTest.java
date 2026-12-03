package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyCsvTest {

    @Test
    void plainTextIsLeftAlone() {
        assertThat(RecAgencyCsv.cell("Sipho Dlamini")).isEqualTo("Sipho Dlamini");
        assertThat(RecAgencyCsv.cell(null)).isEmpty();
    }

    @Test
    void commasAndQuotesAreQuoted() {
        assertThat(RecAgencyCsv.cell("Acme, Cape Town")).isEqualTo("\"Acme, Cape Town\"");
        assertThat(RecAgencyCsv.cell("The \"Big\" Co")).isEqualTo("\"The \"\"Big\"\" Co\"");
    }

    @Test
    void newlinesBecomeSpaces() {
        assertThat(RecAgencyCsv.cell("a\nb\r\nc")).isEqualTo("a b  c");
    }

    @Test
    void textThatLooksLikeAFormulaIsDefused() {
        assertThat(RecAgencyCsv.cell("=HYPERLINK(\"http://x\")")).startsWith("\"'=HYPERLINK");
        assertThat(RecAgencyCsv.cell("+27821234567")).isEqualTo("'+27821234567");
        assertThat(RecAgencyCsv.cell("-1")).isEqualTo("'-1");
        assertThat(RecAgencyCsv.cell("@sum")).isEqualTo("'@sum");
    }

    @Test
    void rowsJoinWithCommas() {
        assertThat(RecAgencyCsv.row(List.of("a", "b,c", "d"))).isEqualTo("a,\"b,c\",d");
    }

    @Test
    void numbersAreWrittenPlain() {
        assertThat(RecAgencyCsv.number(new BigDecimal("1234.5"), 2)).isEqualTo("1234.50");
        assertThat(RecAgencyCsv.number(new BigDecimal("8"), 2)).isEqualTo("8.00");
        assertThat(RecAgencyCsv.number(null, 2)).isEmpty();
    }
}
