package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class LogbookIssueRulesTest {

    private static final LocalDate A = LocalDate.of(2026, 3, 1), B = LocalDate.of(2027, 2, 28);

    @Test
    void nothingToIssueWithoutTrips() {
        assertTrue(LogbookIssueRules.problem(0, A, B).contains("no completed trips"));
        assertNull(LogbookIssueRules.problem(12, A, B));
    }

    @Test
    void theDatesMustMakeSense() {
        assertTrue(LogbookIssueRules.problem(5, B, A).contains("before"));
        assertTrue(LogbookIssueRules.problem(5, A, A.plusDays(800)).contains("two years"));
        assertNull(LogbookIssueRules.problem(5, A, A.plusDays(731)));
    }

    @Test
    void sha256MatchesTheKnownDigest() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", LogbookIssueRules.sha256Hex(LogbookIssueRules.utf8("abc")));
    }

    @Test
    void checkCodeIsTwelveCharactersInGroupsOfFour() {
        assertEquals("BA78-16BF-8F01", LogbookIssueRules.checkCode("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        assertEquals("AB", LogbookIssueRules.checkCode("ab"));
    }

    @Test
    void fileNameHasOnlySafeCharacters() {
        assertEquals("LOG-2027-ABC123MP_2026-03-01_to_2027-02-28.pdf", LogbookIssueRules.fileName("LOG-2027-ABC123MP", A, B));
        assertEquals("LOG-2027-ABCD-D_2026-03-01_to_2027-02-28.pdf", LogbookIssueRules.fileName("LOG-2027-AB/CD-D", A, B));
    }
}
