package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules.Contact;
import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules.Content;
import za.co.handyflow.platform.bookingagency.domain.model.RulebookRules.Faq;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulebookRulesTest {

    private static Content c(String greeting, List<Faq> faqs, List<Contact> contacts) {
        return RulebookRules.clean(new Content(greeting, "", "", faqs, contacts));
    }

    @Test void cleaningTrimsAndDropsBlankRows() {
        Content x = RulebookRules.clean(new Content("  Hello  ", null, " rules ", List.of(new Faq(" ", ""), new Faq(" Hours? ", " 9 to 5 ")),
                List.of(new Contact("", "", "", "", ""), new Contact(" Thandi ", "Owner", "0825551234", "", ""))));
        assertEquals("Hello", x.greeting());
        assertEquals("", x.closing());
        assertEquals("rules", x.bookingRules());
        assertEquals(List.of(new Faq("Hours?", "9 to 5")), x.faqs());
        assertEquals(1, x.contacts().size());
        assertEquals("Thandi", x.contacts().get(0).name());
    }

    @Test void nullListsBecomeEmpty() {
        Content x = RulebookRules.clean(new Content(null, null, null, null, null));
        assertEquals(0, x.faqs().size());
        assertEquals(0, x.contacts().size());
        assertNull(RulebookRules.problem(x));
    }

    @Test void aQuestionNeedsItsAnswerAndTheOtherWayRound() {
        assertTrue(RulebookRules.problem(c("Hi", List.of(new Faq("Hours?", "")), List.of())).contains("Question 1"));
        assertTrue(RulebookRules.problem(c("Hi", List.of(new Faq("", "Nine")), List.of())).contains("Question 1"));
        assertNull(RulebookRules.problem(c("Hi", List.of(new Faq("Hours?", "Nine")), List.of())));
    }

    @Test void aContactNeedsANameAndAWayToReachThem() {
        assertTrue(RulebookRules.problem(c("Hi", List.of(), List.of(new Contact("", "Owner", "0825551234", "", "")))).contains("needs a name"));
        assertTrue(RulebookRules.problem(c("Hi", List.of(), List.of(new Contact("Thandi", "", "", "", "")))).contains("phone number or an email"));
        assertTrue(RulebookRules.problem(c("Hi", List.of(), List.of(new Contact("Thandi", "", "", "not-an-email", "")))).contains("does not look right"));
        assertNull(RulebookRules.problem(c("Hi", List.of(), List.of(new Contact("Thandi", "Owner", "", "t@example.com", "After hours")))));
    }

    @Test void limits() {
        assertTrue(RulebookRules.problem(c("x".repeat(601), List.of(), List.of())).contains("greeting"));
        assertTrue(RulebookRules.problem(new Content("", "", "x".repeat(3001), List.of(), List.of())).contains("booking rules"));
        List<Faq> many = new java.util.ArrayList<>();
        for (int i = 0; i < 31; i++) many.add(new Faq("Q" + i, "A"));
        assertTrue(RulebookRules.problem(c("Hi", many, List.of())).contains("At most 30"));
        assertTrue(RulebookRules.problem(c("Hi", List.of(new Faq("Q", "a".repeat(1001))), List.of())).contains("too long"));
    }

    @Test void sendingNeedsAGreeting() {
        assertTrue(RulebookRules.sendProblem(c("", List.of(new Faq("Q", "A")), List.of())).contains("greeting"));
        assertNull(RulebookRules.sendProblem(c("Good day, Glow Salon.", List.of(), List.of())));
    }

    @Test void whichStatesAllowWhat() {
        assertTrue(RulebookRules.canEdit("DRAFT") && RulebookRules.canEdit("CHANGES_ASKED"));
        assertFalse(RulebookRules.canEdit("SENT") || RulebookRules.canEdit("APPROVED") || RulebookRules.canEdit("SUPERSEDED"));
        assertTrue(RulebookRules.canSend("DRAFT") && RulebookRules.canSend("CHANGES_ASKED"));
        assertFalse(RulebookRules.canSend("SENT"));
        assertTrue(RulebookRules.canWithdraw("SENT"));
        assertFalse(RulebookRules.canWithdraw("DRAFT"));
        assertTrue(RulebookRules.canDecide("SENT"));
        assertFalse(RulebookRules.canDecide("DRAFT") || RulebookRules.canDecide("APPROVED"));
        assertTrue(RulebookRules.canAgree("DRAFT") && RulebookRules.canAgree("SENT") && RulebookRules.canAgree("CHANGES_ASKED"));
        assertFalse(RulebookRules.canAgree("APPROVED") || RulebookRules.canAgree("SUPERSEDED"));
    }

    @Test void notesAreRequired() {
        assertEquals("Say it.", RulebookRules.noteProblem(null, "Say it."));
        assertEquals("Say it.", RulebookRules.noteProblem("  a ", "Say it."));
        assertNull(RulebookRules.noteProblem("By phone", "Say it."));
        assertTrue(RulebookRules.noteProblem("x".repeat(1001), "Say it.").contains("too long"));
    }
}
