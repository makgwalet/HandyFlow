package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The monthly UIF worksheet (audit 3.14). */
class UifWorksheetRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static UifWorksheetRules.Line line(String last, String id, String passport, String earn, String emp, String er) {
        return new UifWorksheetRules.Line("E1", last, "Thandi", id, passport, LocalDate.of(2025, 3, 3), null, d(earn), d(emp), d(er));
    }

    @Test
    void aNormalLineHasNoCheckNote() {
        assertThat(UifWorksheetRules.note(line("Zulu", "9001015800086", null, "20000", "177.12", "177.12")) == null).isTrue();
    }

    @Test
    void missingIdentityAndMissingUifAreFlaggedNotDecided() {
        assertThat(UifWorksheetRules.NO_IDENTITY.equals(UifWorksheetRules.note(line("Zulu", null, " ", "20000", "177.12", "177.12")))).isTrue();
        assertThat(UifWorksheetRules.NO_UIF.equals(UifWorksheetRules.note(line("Zulu", "9001015800086", null, "20000", "0", "0")))).isTrue();
        String both = UifWorksheetRules.note(line("Zulu", "", "", "20000", "0", "0"));
        assertThat(both.contains(UifWorksheetRules.NO_IDENTITY) && both.contains(UifWorksheetRules.NO_UIF)).isTrue();
        // Nothing earned, nothing taken: nothing to check on UIF.
        assertThat(UifWorksheetRules.note(line("Zulu", "9001015800086", null, "0", "0", "0")) == null).isTrue();
    }

    @Test
    void theCsvHasHeadingsOneLinePerPersonAndATotal() {
        String csv = UifWorksheetRules.csv(List.of(line("Zulu", "9001015800086", null, "20000", "177.12", "177.12"),
                line("Nkosi", "9202025800087", null, "10000", "100", "100")));
        String[] rows = csv.split("\r\n");
        assertThat(rows.length == 4).isTrue();
        assertThat(rows[0].startsWith("\uFEFFEmployee number,Surname,First names,ID number,Passport number,Start date,End date,Earnings,UIF employee,UIF employer,UIF total,Check")).isTrue();
        assertThat(rows[1].contains("Zulu,Thandi,9001015800086,,2025-03-03,,20000.00,177.12,177.12,354.24,")).isTrue();
        assertThat(rows[3].equals("Total,,,,,,,30000.00,277.12,277.12,554.24,")).isTrue();
    }

    @Test
    void textThatLooksLikeAFormulaIsNeutralisedAndCommasAreQuoted() {
        String csv = UifWorksheetRules.csv(List.of(line("=cmd|' /C calc'!A0", "9001015800086", null, "1", "0.01", "0.01"),
                line("Van der Merwe, Jr", "9202025800087", null, "1", "0.01", "0.01")));
        assertThat(csv.contains("\r\nE1,'=cmd")).isTrue();
        assertThat(csv.contains("\"Van der Merwe, Jr\"")).isTrue();
        String ids = UifWorksheetRules.csv(List.of(line("Zulu", "=1+1", "+27AB", "1", "0.01", "0.01")));
        assertThat(ids.contains(",'=1+1,'+27AB,")).isTrue();
    }

    @Test
    void theWorksheetAgreesWithTheEmp201OnlyWhenTheUifAddsUp() {
        List<UifWorksheetRules.Line> ls = List.of(line("Zulu", "9001015800086", null, "20000", "177.12", "177.12"));
        assertThat(UifWorksheetRules.agreesWith(ls, d("354.24"))).isTrue();
        assertThat(UifWorksheetRules.agreesWith(ls, d("354.25"))).isFalse();
        assertThat(UifWorksheetRules.agreesWith(List.of(), null)).isTrue();
    }

    @Test
    void theFileNameNamesTheMonth() {
        assertThat("UIF-worksheet-2026-11.csv".equals(UifWorksheetRules.filename(LocalDate.of(2026, 11, 30)))).isTrue();
        assertThat("UIF-worksheet-month.csv".equals(UifWorksheetRules.filename(null))).isTrue();
    }
}
