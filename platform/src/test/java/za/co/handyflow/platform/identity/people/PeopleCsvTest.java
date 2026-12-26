package za.co.handyflow.platform.identity.people;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PeopleCsvTest {

    private static List<PeopleCsv.Row> read(String s) { return PeopleCsv.read(s.getBytes(StandardCharsets.UTF_8)); }

    @Test @DisplayName("The template can be read back")
    void template() {
        PeopleCsv.Row r = read(PeopleCsv.TEMPLATE).get(0);
        assertEquals(new PeopleCsv.Row(2, "thandi@example.com", "Thandi", "Mokoena", "Site manager", "Operations", "EMPLOYEE"), r);
    }

    @Test @DisplayName("Semicolons, other headings in another order, a byte order mark and Windows letters, as Excel writes them")
    void excel() {
        assertEquals(new PeopleCsv.Row(2, "a@b.co.za", "Zoë", "Müller", "", "", ""), read("\uFEFFSurname;E-mail;First Name\r\nMüller; A@B.co.za ;Zoë\r\n").get(0));
        assertEquals("Zoë", PeopleCsv.read("email,first name,last name\na@b.co.za,Zoë,M\n".getBytes(Charset.forName("windows-1252"))).get(0).firstName());
    }

    @Test @DisplayName("Line numbers are those of the spreadsheet, blank lines and quoted cells included")
    void numbers() {
        List<PeopleCsv.Row> rows = read("email,first_name,last_name,job_title\n\na@b.co.za,A,B,\"Driver, \"\"heavy\"\"\"\n,,,\nc@d.co.za,C,D");
        assertEquals(List.of(3, 5), rows.stream().map(PeopleCsv.Row::line).toList());
        assertEquals("Driver, \"heavy\"", rows.get(0).jobTitle());
        assertEquals("", rows.get(1).jobTitle());
    }

    @Test @DisplayName("A file that cannot be used says why")
    void unusable() {
        for (String[] c : new String[][]{{"", "empty"}, {"email,first_name\na@b.c,A", "Missing: last_name"}, {"email,first_name,last_name\n", "no people"}, {"email,email,first_name,last_name\n", "twice"},
                {"PK\u0003\u0004", "not a CSV"}, {"email,first_name,last_name\n\"a@b.c,A,B\n", "never closed"}})
            assertTrue(assertThrows(PeopleCsv.Unreadable.class, () -> read(c[0])).getMessage().contains(c[1]), c[1]);
    }

    @Test @DisplayName("A name that a spreadsheet would run as a formula stays text")
    void formulas() {
        assertEquals("2,'=1+1,\"a \"\"b\"\", c\"\r\n", PeopleCsv.line(2, "=1+1", "a \"b\", c"));
        assertEquals(",\r\n", PeopleCsv.line(null, ""));
    }
}
