package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyAssessmentRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

    private static RecAgencyAssessmentRules.Clean ok(String status, String result, String score, String max) {
        return RecAgencyAssessmentRules.check("skills_test", " Excel test ", " TestCo ", TODAY.minusDays(2), status, result,
                score == null ? null : new BigDecimal(score), max == null ? null : new BigDecimal(max), "  ok ", TODAY);
    }

    @Test
    void aCompletedAssessmentWithAScoreIsTidied() {
        var c = ok("completed", "pass", "42", "50");
        assertThat(c.kind()).isEqualTo("SKILLS_TEST");
        assertThat(c.title()).isEqualTo("Excel test");
        assertThat(c.provider()).isEqualTo("TestCo");
        assertThat(c.result()).isEqualTo("PASS");
        assertThat(c.score()).isEqualByComparingTo("42.00");
        assertThat(c.notes()).isEqualTo("ok");
        assertThat(RecAgencyAssessmentRules.percent(c.score(), c.maxScore())).isEqualTo(84);
    }

    @Test
    void aCompletedAssessmentNeedsAResultAndAPendingOneCannotHaveOne() {
        assertThatThrownBy(() -> ok("COMPLETED", null, null, null)).hasMessageContaining("Record the result");
        assertThatThrownBy(() -> ok("COMPLETED", "MAYBE", null, null)).hasMessageContaining("Record the result");
        assertThatThrownBy(() -> ok("PENDING", "PASS", null, null)).hasMessageContaining("once the assessment is completed");
        assertThatThrownBy(() -> ok("PENDING", null, "5", "10")).hasMessageContaining("once the assessment is completed");
        assertThat(ok("PENDING", null, null, null).result()).isNull();
    }

    @Test
    void aScoreNeedsWhatItIsOutOfAndStaysWithinIt() {
        assertThatThrownBy(() -> ok("COMPLETED", "PASS", "5", null)).hasMessageContaining("both the score");
        assertThatThrownBy(() -> ok("COMPLETED", "PASS", null, "10")).hasMessageContaining("both the score");
        assertThatThrownBy(() -> ok("COMPLETED", "PASS", "11", "10")).hasMessageContaining("between 0 and 10");
        assertThatThrownBy(() -> ok("COMPLETED", "PASS", "-1", "10")).hasMessageContaining("between 0 and");
        assertThatThrownBy(() -> ok("COMPLETED", "PASS", "5", "0")).hasMessageContaining("out of a number");
        assertThat(RecAgencyAssessmentRules.percent(null, null)).isNull();
    }

    @Test
    void datesKindAndNameAreChecked() {
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("NOPE", "x", null, TODAY, "PENDING", null, null, null, null, TODAY)).hasMessageContaining("kind");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("OTHER", " ", null, TODAY, "PENDING", null, null, null, null, TODAY)).hasMessageContaining("name");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("OTHER", "x", null, null, "PENDING", null, null, null, null, TODAY)).hasMessageContaining("when");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("OTHER", "x", null, TODAY.plusDays(1), "COMPLETED", "PASS", null, null, null, TODAY)).hasMessageContaining("future");
        assertThat(RecAgencyAssessmentRules.check("OTHER", "x", null, TODAY.plusDays(7), "PENDING", null, null, null, null, TODAY).status()).isEqualTo("PENDING");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("OTHER", "x".repeat(121), null, TODAY, "PENDING", null, null, null, null, TODAY)).hasMessageContaining("too long");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.check("OTHER", "x", null, TODAY, "PENDING", null, null, null, "n".repeat(2001), TODAY)).hasMessageContaining("too long");
    }

    @Test
    void onlyDocumentsAndPicturesUpToTenMegabytes() {
        RecAgencyAssessmentRules.checkFile("report.PDF", 1000);
        RecAgencyAssessmentRules.checkFile("scan.jpeg", 1000);
        assertThatThrownBy(() -> RecAgencyAssessmentRules.checkFile("run.exe", 1000)).hasMessageContaining("PDF");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.checkFile("noext", 1000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyAssessmentRules.checkFile("a.pdf", 0)).hasMessageContaining("Choose");
        assertThatThrownBy(() -> RecAgencyAssessmentRules.checkFile("a.pdf", 11L * 1024 * 1024)).hasMessageContaining("too big");
    }
}
