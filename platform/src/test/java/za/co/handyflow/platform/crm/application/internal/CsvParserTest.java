package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvParserTest {
    private static String show(List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        for (String[] r : rows) sb.append(Arrays.toString(r)).append('|');
        return sb.toString();
    }

    @Test
    void aSimpleFileGivesItsRows() {
        assertThat(show(CsvParser.parse("name,email\nAcme,a@b.co\nBeta,b@b.co\n"))).isEqualTo("[name, email]|[Acme, a@b.co]|[Beta, b@b.co]|");
    }

    @Test
    void windowsAndOldMacLineEndingsWork() {
        assertThat(show(CsvParser.parse("a,b\r\n1,2\r\n3,4"))).isEqualTo("[a, b]|[1, 2]|[3, 4]|");
        assertThat(show(CsvParser.parse("a,b\r1,2\r"))).isEqualTo("[a, b]|[1, 2]|");
    }

    @Test
    void aQuotedFieldKeepsItsCommasQuotesAndLineBreaks() {
        String text = "name,address\n\"Smith, John\",\"12 Main Rd\nDurban\"\n\"He said \"\"hi\"\"\",x\n";
        assertThat(show(CsvParser.parse(text))).isEqualTo("[name, address]|[Smith, John, 12 Main Rd\nDurban]|[He said \"hi\", x]|");
    }

    @Test
    void theByteOrderMarkIsDropped() {
        assertThat(CsvParser.parse("\uFEFFname,email\nA,b").get(0)[0]).isEqualTo("name");
    }

    @Test
    void blankLinesAreSkippedButAnEmptyQuotedFieldIsKept() {
        assertThat(show(CsvParser.parse("a,b\n\n1,2\n   \n"))).isEqualTo("[a, b]|[1, 2]|");
        assertThat(CsvParser.parse("a\n\"\"\n").size()).isEqualTo(2);
    }

    @Test
    void emptyTrailingFieldsStayAsEmptyStrings() {
        List<String[]> rows = CsvParser.parse("a,b,c\n1,,\n");
        assertThat(rows.get(1).length).isEqualTo(3);
        assertThat(rows.get(1)[1]).isEqualTo("");
    }

    @Test
    void aSemicolonFileIsRecognisedAndAnAddressCommaIsNotASeparator() {
        String text = "name;address;city\nAcme;12 Main Rd, Suite 4;Durban\n";
        assertThat(CsvParser.detectDelimiter(text)).isEqualTo(';');
        assertThat(CsvParser.parse(text).get(1)[1]).isEqualTo("12 Main Rd, Suite 4");
    }

    @Test
    void aTabFileIsRecognised() {
        String text = "name\temail\nAcme\ta@b.co\n";
        assertThat(CsvParser.detectDelimiter(text)).isEqualTo('\t');
        assertThat(CsvParser.parse(text).get(1)[1]).isEqualTo("a@b.co");
    }

    @Test
    void aQuotedHeaderDoesNotConfuseTheSeparator() {
        assertThat(CsvParser.detectDelimiter("\"a;b\",c,d\n1,2,3")).isEqualTo(',');
    }

    @Test
    void emptyTextGivesNoRows() {
        assertThat(CsvParser.parse("").size()).isEqualTo(0);
        assertThat(CsvParser.parse(null).size()).isEqualTo(0);
    }
}
