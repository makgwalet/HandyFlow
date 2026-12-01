package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CsvRulesTest {
    @Test
    void aPlainFieldIsLeftAlone() {
        assertThat(CsvRules.field("Acme Plumbing")).isEqualTo("Acme Plumbing");
        assertThat(CsvRules.field(null)).isEqualTo("");
        assertThat(CsvRules.field("")).isEqualTo("");
    }

    @Test
    void commasQuotesAndLineBreaksAreQuoted() {
        assertThat(CsvRules.field("Smith, John")).isEqualTo("\"Smith, John\"");
        assertThat(CsvRules.field("He said \"hi\"")).isEqualTo("\"He said \"\"hi\"\"\"");
        assertThat(CsvRules.field("12 Main Rd\nDurban")).isEqualTo("\"12 Main Rd\nDurban\"");
    }

    @Test
    void aCellThatStartsLikeAFormulaIsDefused() {
        assertThat(CsvRules.field("=HYPERLINK(\"http://evil\",\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"http://evil\"\",\"\"x\"\")\"");
        assertThat(CsvRules.field("+27821234567")).isEqualTo("'+27821234567");
        assertThat(CsvRules.field("-1+1")).isEqualTo("'-1+1");
        assertThat(CsvRules.field("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(CsvRules.field("\tx")).isEqualTo("'\tx");
    }

    @Test
    void anEqualsSignInTheMiddleIsNotTouched() {
        assertThat(CsvRules.field("Smith=Jones")).isEqualTo("Smith=Jones");
    }

    @Test
    void aRowEndsWithCrLf() {
        assertThat(CsvRules.row(new String[]{"a", "b,c", null})).isEqualTo("a,\"b,c\",\r\n");
    }

    @Test
    void theByteOrderMarkIsTheUtf8SignatureCharacter() {
        assertThat((int) CsvRules.BOM).isEqualTo(0xFEFF);
    }
}
