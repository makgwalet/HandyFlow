package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeskKbRulesTest {

    @Test
    void anArticleNeedsATitleTextAndAKnownAudience() {
        assertThat(DeskKbRules.problem("T", "s", "b", "PUBLIC")).isNull();
        assertThat(DeskKbRules.problem(" ", "s", "b", "PUBLIC")).isEqualTo("Give the article a title.");
        assertThat(DeskKbRules.problem("T", "s", " ", "PUBLIC")).isEqualTo("Write the article text.");
        assertThat(DeskKbRules.problem("T", "s", "b", "SECRET")).isEqualTo("Audience must be INTERNAL or PUBLIC.");
        assertThat(DeskKbRules.problem("x".repeat(201), null, "b", "PUBLIC")).contains("too long");
        assertThat(DeskKbRules.problem("T", "y".repeat(501), "b", "PUBLIC")).contains("too long");
        assertThat(DeskKbRules.problem("T", null, "z".repeat(20001), "PUBLIC")).contains("too long");
    }

    @Test
    void statusMovesFollowTheLifecycle() {
        assertThat(DeskKbRules.canMove("DRAFT", "PUBLISHED")).isTrue();
        assertThat(DeskKbRules.canMove("DRAFT", "ARCHIVED")).isFalse();
        assertThat(DeskKbRules.canMove("PUBLISHED", "ARCHIVED")).isTrue();
        assertThat(DeskKbRules.canMove("PUBLISHED", "DRAFT")).isTrue();
        assertThat(DeskKbRules.canMove("ARCHIVED", "PUBLISHED")).isFalse();
        assertThat(DeskKbRules.canMove("ARCHIVED", "DRAFT")).isTrue();
        assertThat(DeskKbRules.canMove("DRAFT", "DRAFT")).isFalse();
    }

    @Test
    void searchWordsDropFillerAndRepeats() {
        assertThat(DeskKbRules.terms("How do I reset my WiFi password?")).containsExactly("reset", "wifi", "password");
        assertThat(DeskKbRules.terms("Password password PASSWORD")).containsExactly("password");
        assertThat(DeskKbRules.terms(null)).isEmpty();
        assertThat(DeskKbRules.terms("a b c")).isEmpty();
        assertThat(DeskKbRules.terms("one1 two22 three33 four44 five55 six666 seven77 eight88 nine999")).hasSize(8);
    }

    @Test
    void titlesCountMoreThanSummariesAndBodies() {
        List<String> t = DeskKbRules.terms("reset password");
        assertThat(DeskKbRules.score(t, "Reset your password", "Steps", "Open settings")).isEqualTo(10);
        assertThat(DeskKbRules.score(t, "Printer", "How to reset a printer password", "body")).isEqualTo(6);
        assertThat(DeskKbRules.score(t, "Other", "none", "Click reset, then password")).isEqualTo(2);
        assertThat(DeskKbRules.score(t, "Printer", "jam", "paper")).isZero();
        assertThat(DeskKbRules.score(List.of(), "a", "b", "c")).isZero();
    }

    @Test
    void previewsAreShortAndFlat() {
        assertThat(DeskKbRules.snippet("Short summary", "body", 100)).isEqualTo("Short summary");
        assertThat(DeskKbRules.snippet(null, "one two three four five six", 14)).isEqualTo("one two three...");
        assertThat(DeskKbRules.snippet("  ", "  spaced   out  ", 50)).isEqualTo("spaced out");
    }
}
