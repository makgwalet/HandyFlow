package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationLinkRules;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ConfirmationLinkRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-10T08:00:00Z");

    @Test void tokensAreLongRandomAndHashedConsistently() {
        String a = ConfirmationLinkRules.newToken(), b = ConfirmationLinkRules.newToken();
        assertTrue(ConfirmationLinkRules.looksLikeToken(a));
        assertFalse(ConfirmationLinkRules.looksLikeToken("short"));
        assertFalse(a.equals(b));
        assertEquals(64, ConfirmationLinkRules.hash(a).length());
        assertEquals(ConfirmationLinkRules.hash(a), ConfirmationLinkRules.hash(a));
        assertFalse(ConfirmationLinkRules.hash(a).equals(ConfirmationLinkRules.hash(b)));
    }

    @Test void aLinkNeedsASentConfirmationAndOnlyOneLiveLink() {
        assertNull(ConfirmationLinkRules.createProblem("SENT", false, null, false, null));
        assertNotNull(ConfirmationLinkRules.createProblem("DRAFT", false, null, false, null));
        assertNotNull(ConfirmationLinkRules.createProblem("SENT", true, null, false, null));
        assertNotNull(ConfirmationLinkRules.createProblem("SENT", false, 91, false, null));
        assertNotNull(ConfirmationLinkRules.createProblem("SENT", false, 10, true, null));
        assertNull(ConfirmationLinkRules.createProblem("NO_REPLY", false, 10, true, new BigDecimal("5")));
    }

    @Test void aLinkOpensOnlyWhileActiveUnexpiredAndTheConfirmationIsOutstanding() {
        Instant later = NOW.plusSeconds(60);
        assertNull(ConfirmationLinkRules.openProblem("ACTIVE", later, NOW, "SENT"));
        assertNotNull(ConfirmationLinkRules.openProblem("ACTIVE", NOW, NOW, "SENT"));
        assertNotNull(ConfirmationLinkRules.openProblem("ANSWERED", later, NOW, "SENT"));
        assertNotNull(ConfirmationLinkRules.openProblem("REVOKED", later, NOW, "SENT"));
        assertNotNull(ConfirmationLinkRules.openProblem("ACTIVE", later, NOW, "REPLIED"));
        assertNotNull(ConfirmationLinkRules.openProblem(null, null, NOW, null));
    }

    @Test void theAnswerNeedsANameAndAnAmountWhenNoneWasShownOrItDiffers() {
        assertNull(ConfirmationLinkRules.answerProblem(true, null, true, "Thandi", null, null));
        assertNotNull(ConfirmationLinkRules.answerProblem(true, null, false, "Thandi", null, null));
        assertNotNull(ConfirmationLinkRules.answerProblem(null, null, true, "Thandi", null, null));
        assertNotNull(ConfirmationLinkRules.answerProblem(true, null, true, " ", null, null));
        assertNotNull(ConfirmationLinkRules.answerProblem(false, new BigDecimal("10"), true, "T", null, null));
        assertNull(ConfirmationLinkRules.answerProblem(false, new BigDecimal("10"), true, "T", null, "Paid on 3 Dec"));
        assertNotNull(ConfirmationLinkRules.answerProblem(true, null, true, "T", null, "x".repeat(2001)));
    }

    @Test void theRecordedAmountIsTheBooksOnlyWhenAgreedToAShownAmount() {
        BigDecimal book = new BigDecimal("100.00"), given = new BigDecimal("90.00");
        assertEquals(book, ConfirmationLinkRules.amountToRecord(true, true, book, null));
        assertEquals(given, ConfirmationLinkRules.amountToRecord(false, true, book, given));
        assertEquals(given, ConfirmationLinkRules.amountToRecord(true, false, book, given));
    }

    @Test void aReviewIsOnceOnlyAndSettingAsideNeedsAReason() {
        assertNull(ConfirmationLinkRules.reviewProblem("PENDING", "accept", null));
        assertNotNull(ConfirmationLinkRules.reviewProblem("ACCEPTED", "accept", null));
        assertNotNull(ConfirmationLinkRules.reviewProblem("PENDING", "dismiss", " "));
        assertNull(ConfirmationLinkRules.reviewProblem("PENDING", "dismiss", "Not from the bank"));
    }

    @Test void emailAddressIsCheckedAndOptional() {
        assertNull(ConfirmationLinkRules.emailProblem(null));
        assertNull(ConfirmationLinkRules.emailProblem("  "));
        assertNull(ConfirmationLinkRules.emailProblem("thandi@bank.co.za"));
        assertNotNull(ConfirmationLinkRules.emailProblem("thandi"));
        assertNotNull(ConfirmationLinkRules.emailProblem("a@b.co\r\nBcc: x@y.com"));
        assertNotNull(ConfirmationLinkRules.emailProblem("x".repeat(250) + "@b.co"));
    }

    @Test void theEmailEscapesNamesAndHasNoHeaderBreaks() {
        String html = ConfirmationLinkRules.emailHtml("Smit <b>& Co", "Zeta \"Ltd\"", "First <script>", "12'3", "https://app/confirm/abc", java.time.LocalDate.of(2027, 1, 9));
        assertFalse(html.contains("<script>"));
        assertFalse(html.contains("<b>"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertTrue(html.contains("https://app/confirm/abc"));
        assertTrue(html.contains("2027-01-09"));
        assertFalse(ConfirmationLinkRules.emailSubject("A\r\nBcc: x").contains("\n"));
    }
}
