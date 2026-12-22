package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.UifDeclarationRules.Line;
import za.co.handyflow.platform.hr.domain.model.UifDeclarationRules.Settings;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UifDeclarationRulesTest {

    private static final Settings S = new Settings("1234568", "7123456789", "Thandi Dlamini", "0115550000", "pay@example.co.za");
    private static final LocalDate END = LocalDate.of(2026, 11, 30);

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static Line line(String id, String status, String endType, LocalDate end, String rem, String ee, String er, boolean agrees) {
        return new Line("E1", id, null, "Nkosi", "Sipho", LocalDate.of(1990, 5, 1), LocalDate.of(2020, 1, 1), end, status, endType,
                d(rem), d(ee).multiply(d("100")), d(ee), d(er), agrees);
    }

    @Test
    void referenceIsDigitsOnlyAndKeepsLeadingZeros() {
        assertThat(UifDeclarationRules.normaliseReference("123456/8")).isEqualTo("1234568");
        assertThat(UifDeclarationRules.reference9("1234568")).isEqualTo("001234568");
        assertThat(UifDeclarationRules.referenceProblem("ABC") != null).isTrue();
        assertThat(UifDeclarationRules.referenceProblem("1234567/8") == null).isTrue();
        assertThat(UifDeclarationRules.referenceProblem("1234567890") != null).isTrue();
    }

    @Test
    void fileNameIsLastEightDigitsAndThreeDigitNumber() {
        assertThat(UifDeclarationRules.filename("12345678", 3)).isEqualTo("12345678.003");
        assertThat(UifDeclarationRules.filename("1234568", 12)).isEqualTo("01234568.012");
        assertThat(UifDeclarationRules.fileNumberProblem(0) != null).isTrue();
        assertThat(UifDeclarationRules.fileNumberProblem(1000) != null).isTrue();
        assertThat(UifDeclarationRules.fileNumberProblem(999) == null).isTrue();
    }

    @Test
    void payeNumberMustBeTenDigitsStartingWithSeven() {
        assertThat(UifDeclarationRules.payeProblem(null) == null).isTrue();
        assertThat(UifDeclarationRules.payeProblem("7123456789") == null).isTrue();
        assertThat(UifDeclarationRules.payeProblem("8123456789") != null).isTrue();
        assertThat(UifDeclarationRules.payeProblem("712345678") != null).isTrue();
    }

    @Test
    void contactAndReasonAreChecked() {
        assertThat(UifDeclarationRules.contactProblem("", "0115550000", null) != null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("A", "", null) != null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("A", "1", "bad") != null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("A", "1", null) == null).isTrue();
        assertThat(UifDeclarationRules.reasonProblem("ok") != null).isTrue();
        assertThat(UifDeclarationRules.reasonProblem("Registered") == null).isTrue();
    }

    @Test
    void contactPersonIsAtMostThirtyCharacters() {
        assertThat(UifDeclarationRules.contactProblem("a".repeat(30), "1", null) == null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("a".repeat(31), "1", null) != null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("A", "1".repeat(16), null) == null).isTrue();
        assertThat(UifDeclarationRules.contactProblem("A", "1".repeat(17), null) != null).isTrue();
    }

    @Test
    void anIdThatIsNotThirteenDigitsIsNotSentAsAnIdNumber() {
        Line l = new Line("E4", "800101500908", null, "Dube", "Lee", LocalDate.of(1980, 1, 1), LocalDate.of(2021, 3, 1), null, "ACTIVE", null,
                d("100.00"), d("100.00"), d("1.00"), d("1.00"), true);
        String row = UifDeclarationRules.build(S, END, false, List.of(l)).content().split("\r\n")[1];
        assertThat(row.startsWith("\"UIWK\",\"001234568\",,\"800101500908\",\"E4\"")).isTrue();
    }

    @Test
    void statusCodeMapsOnlyWhatTheDepartmentHasAReasonFor() {
        assertThat(UifDeclarationRules.statusCode("ACTIVE", null, null, END)).isEqualTo("01");
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.RESIGNATION, END, END)).isEqualTo("06");
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.RETRENCHMENT, END, END)).isEqualTo("11");
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.CONTRACT_END, END, END)).isEqualTo("05");
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.SUMMARY_DISMISSAL, END, END)).isEqualTo("04");
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.MUTUAL, END, END) == null).isTrue();
        assertThat(UifDeclarationRules.statusCode("TERMINATED", null, END, END) == null).isTrue();
        // leaves after the month: still active in it
        assertThat(UifDeclarationRules.statusCode("TERMINATED", NoticeRules.RESIGNATION, END.plusDays(5), END)).isEqualTo("01");
    }

    @Test
    void textIsAsciiWithoutQuotesOrCommas() {
        assertThat(UifDeclarationRules.text("Zoë \"Z\", Nkosi", 50)).isEqualTo("Zoe Z  Nkosi");
        assertThat(UifDeclarationRules.text("abcdef", 3)).isEqualTo("abc");
        assertThat(UifDeclarationRules.text("a\u4e2db", 10)).isEqualTo("a?b");
    }

    @Test
    void fileHasCreatorEmployeeAndEmployerRecordsInOrder() {
        var d = UifDeclarationRules.build(S, END, false, List.of(line("8001015009087", "ACTIVE", null, null, "17712.00", "177.12", "177.12", true)));
        String[] rows = d.content().split("\r\n");
        assertThat(rows.length == 3).isTrue();
        assertThat(rows[0]).isEqualTo("\"UICR\",\"U2\",\"E03\",\"001234568\",\"TEST\",\"Thandi Dlamini\",\"0115550000\",\"pay@example.co.za\",202611");
        assertThat(rows[1]).isEqualTo("\"UIWK\",\"001234568\",8001015009087,,\"E1\",\"Nkosi\",\"Sipho\",19900501,20200101,,01,,17712.00,17712.00,354.24,,,");
        assertThat(rows[2]).isEqualTo("\"UIEM\",\"001234568\",7123456789,17712.00,17712.00,354.24,1,\"pay@example.co.za\"");
        assertThat(d.content().endsWith("\r\n")).isTrue();
    }

    @Test
    void everyEmployeeRecordHasEighteenFieldsAndEmployerEight() {
        var d = UifDeclarationRules.build(S, END, true, List.of(line("8001015009087", "ACTIVE", null, null, "100.00", "1.00", "1.00", true)));
        String[] rows = d.content().split("\r\n");
        assertThat(rows[0].split(",", -1).length == 9).isTrue();
        assertThat(rows[1].split(",", -1).length == 18).isTrue();
        assertThat(rows[2].split(",", -1).length == 8).isTrue();
        assertThat(rows[0].contains("\"LIVE\"")).isTrue();
    }

    @Test
    void passportGoesInTheOtherNumberField() {
        Line l = new Line("E2", null, "A1234567", "Banda", "Joy", LocalDate.of(1985, 2, 2), LocalDate.of(2021, 3, 1), null, "ACTIVE", null,
                d("100.00"), d("100.00"), d("1.00"), d("1.00"), true);
        String row = UifDeclarationRules.build(S, END, false, List.of(l)).content().split("\r\n")[1];
        assertThat(row.startsWith("\"UIWK\",\"001234568\",,\"A1234567\",\"E2\"")).isTrue();
    }

    @Test
    void problemsAreListedAndNothingIsGuessed() {
        Line noId = new Line("E3", null, null, "Zulu", "Ann", null, null, END, "TERMINATED", NoticeRules.MUTUAL,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false);
        var d = UifDeclarationRules.build(S, END, false, List.of(noId));
        String all = String.join("|", d.problems());
        assertThat(all.contains("no 13-digit ID number or passport")).isTrue();
        assertThat(all.contains("no date of birth")).isTrue();
        assertThat(all.contains("no start date")).isTrue();
        assertThat(all.contains("employment status is blank")).isTrue();
        assertThat(all.contains("reason for no contribution")).isTrue();
        assertThat(all.contains("Check the payslips")).isTrue();
        // the status and reason fields are empty, not invented
        assertThat(d.content().split("\r\n")[1].endsWith(",,,0.00,0.00,0.00,,,")).isTrue();
    }

    @Test
    void employerTotalsEqualTheSumOfEmployees() {
        var d = UifDeclarationRules.build(S, END, false, List.of(
                line("8001015009087", "ACTIVE", null, null, "1000.00", "10.00", "10.00", true),
                line("8001015009087", "ACTIVE", null, null, "2000.00", "20.00", "20.00", true)));
        assertThat(d.totalRemuneration().compareTo(d38("3000.00")) == 0).isTrue();
        assertThat(d.totalUif().compareTo(d38("60.00")) == 0).isTrue();
        assertThat(d.employees() == 2).isTrue();
        assertThat(d.content().split("\r\n")[3].endsWith(",3000.00,3000.00,60.00,2,\"pay@example.co.za\"")).isTrue();
    }

    @Test
    void noPayeNumberLeavesThatFieldEmpty() {
        Settings noPaye = new Settings("1234568", null, "T", "1", null);
        String emp = UifDeclarationRules.build(noPaye, END, false, List.of(line("8001015009087", "ACTIVE", null, null, "1.00", "0.01", "0.01", true)))
                .content().split("\r\n")[2];
        assertThat(emp).isEqualTo("\"UIEM\",\"001234568\",,1.00,1.00,0.02,1,");
    }

    private static BigDecimal d38(String v) { return new BigDecimal(v); }
}
