package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.FicaProfileRules.Flag;
import za.co.handyflow.platform.accountant.application.internal.FicaProfileRules.Person;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FicaProfileRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static Person person(String name, String status) { return new Person("l-" + name, name, "DIRECTOR", status, null, null); }
    private static List<Flag> flags(String entity, boolean owners, LocalDate review, Person... ps) {
        return FicaProfileRules.flags(entity, "Retail", "ZA", "Tax and accounting", "Trading income", owners, review, List.of(ps), TODAY);
    }

    @Test void completeCleanProfileIsOk() {
        var f = flags("PTY_LTD", true, TODAY.plusMonths(6), person("Thandi", "NOT_PEP"));
        assertTrue(f.isEmpty());
        assertEquals("OK", FicaProfileRules.overall(f));
    }
    @Test void foreignPepIsHigh() {
        var f = flags("PTY_LTD", true, null, person("Jean", "FOREIGN_PEP"));
        assertEquals("HIGH", FicaProfileRules.overall(f));
        assertTrue(f.get(0).text().contains("foreign politically exposed"));
    }
    @Test void domesticPepAndAssociateNeedIndividualAssessment() {
        assertEquals("REVIEW", FicaProfileRules.overall(flags("PTY_LTD", true, null, person("A", "DOMESTIC_PEP"))));
        assertEquals("REVIEW", FicaProfileRules.overall(flags("PTY_LTD", true, null, person("B", "FAMILY_OR_ASSOCIATE"))));
        assertTrue(flags("PTY_LTD", true, null, person("A", "DOMESTIC_PEP")).get(0).text().contains("individual assessment"));
    }
    @Test void uncheckedPersonIsMissingNotClear() {
        var f = flags("PTY_LTD", true, null, person("Sipho", "UNKNOWN"));
        assertEquals("INCOMPLETE", FicaProfileRules.overall(f));
    }
    @Test void highBeatsReviewBeatsMissing() {
        var f = flags("PTY_LTD", false, TODAY.minusDays(1), person("A", "FOREIGN_PEP"), person("B", "DOMESTIC_PEP"));
        assertEquals("HIGH", FicaProfileRules.overall(f));
        assertEquals("REVIEW", FicaProfileRules.overall(f.stream().filter(x -> !"HIGH".equals(x.level())).toList()));
    }
    @Test void companyWithNobodyLinkedIsMissingButIndividualIsNot() {
        assertTrue(flags("PTY_LTD", true, null).stream().anyMatch(x -> x.text().contains("No owners, directors")));
        assertTrue(flags("INDIVIDUAL", false, null).isEmpty());
    }
    @Test void missingFieldsAreListed() {
        var f = FicaProfileRules.flags("INDIVIDUAL", null, " ", null, "", false, null, List.of(), TODAY);
        assertEquals(4, f.size());
        assertEquals("INCOMPLETE", FicaProfileRules.overall(f));
    }
    @Test void overdueReviewIsFlagged() {
        assertTrue(flags("INDIVIDUAL", false, TODAY.minusDays(1)).stream().anyMatch(x -> x.text().contains("review was due")));
        assertTrue(flags("INDIVIDUAL", false, TODAY).isEmpty());
    }

    @Test void profileValidation() {
        assertTrue(FicaProfileRules.profileProblems("a", "ZA", "b", "c", null).isEmpty());
        assertTrue(FicaProfileRules.profileProblems(null, null, null, null, null).isEmpty());
        assertFalse(FicaProfileRules.profileProblems("a", "ZAF", "b", "c", null).isEmpty());
        assertFalse(FicaProfileRules.profileProblems("x".repeat(121), "ZA", null, null, null).isEmpty());
    }
    @Test void personValidation() {
        assertTrue(FicaProfileRules.personProblems("UNKNOWN", null, null, null, TODAY).isEmpty());
        assertFalse(FicaProfileRules.personProblems("BOGUS", "OTHER", TODAY, null, TODAY).isEmpty());
        assertFalse(FicaProfileRules.personProblems("NOT_PEP", null, TODAY, null, TODAY).isEmpty());          // no method
        assertFalse(FicaProfileRules.personProblems("NOT_PEP", "OTHER", null, null, TODAY).isEmpty());        // no date
        assertFalse(FicaProfileRules.personProblems("NOT_PEP", "OTHER", TODAY.plusDays(1), null, TODAY).isEmpty());
        assertTrue(FicaProfileRules.personProblems("NOT_PEP", "PUBLIC_SOURCES", TODAY, null, TODAY).isEmpty());
        assertFalse(FicaProfileRules.personProblems("FOREIGN_PEP", "SCREENING_SERVICE", TODAY, " ", TODAY).isEmpty()); // needs a note
        assertTrue(FicaProfileRules.personProblems("FOREIGN_PEP", "SCREENING_SERVICE", TODAY, "Minister of Finance", TODAY).isEmpty());
    }
    @Test void defaultReviewIsTwelveMonths() { assertEquals(LocalDate.of(2027, 12, 3), FicaProfileRules.defaultNextReview(TODAY)); }
}
