package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyInterviewReplyTest {

    private static RecAgencyInterview interview(Instant at) {
        return RecAgencyInterview.book(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, "VIDEO", at, 60, null, null, null, null);
    }

    @Test
    void theReplyTokenIsMadeOnceAndIsNotGuessable() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        String t = i.ensureResponseToken();
        assertThat(t).hasSizeGreaterThanOrEqualTo(40).matches("[A-Za-z0-9_-]+");
        assertThat(i.ensureResponseToken()).isEqualTo(t);
        assertThat(interview(Instant.now().plus(Duration.ofDays(2))).ensureResponseToken()).isNotEqualTo(t);
    }

    @Test
    void aCandidateCanConfirmThenDeclineWithANote() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        i.candidateRespond("CONFIRMED", null);
        assertThat(i.getCandidateResponse()).isEqualTo("CONFIRMED");
        i.candidateRespond("DECLINED", "  Family emergency ");
        assertThat(i.getCandidateResponse()).isEqualTo("DECLINED");
        assertThat(i.getCandidateResponseNote()).isEqualTo("Family emergency");
        assertThat(i.getCandidateResponseAt()).isNotNull();
    }

    @Test
    void onlyConfirmedOrDeclinedAndOnlyForABookedFutureInterview() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        assertThatThrownBy(() -> i.candidateRespond("MAYBE", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> i.candidateRespond("DECLINED", "x".repeat(301))).isInstanceOf(IllegalArgumentException.class);
        i.finish("CANCELLED", null);
        assertThat(i.canAnswer()).isFalse();
        assertThatThrownBy(() -> i.candidateRespond("CONFIRMED", null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anInterviewInThePastCannotBeAnswered() {
        var i = interview(Instant.now().minus(Duration.ofHours(1)));
        assertThat(i.canAnswer()).isFalse();
        assertThatThrownBy(() -> i.candidateRespond("CONFIRMED", null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void movingTheInterviewClearsTheAnswerSoTheCandidateConfirmsTheNewTime() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        i.candidateRespond("DECLINED", "Not that day");
        i.reschedule(Instant.now().plus(Duration.ofDays(3)), null, null, null, null);
        assertThat(i.getCandidateResponse()).isNull();
        assertThat(i.getCandidateResponseNote()).isNull();
        assertThat(i.getCandidateResponseAt()).isNull();
    }

    @Test
    void erasingACandidateDropsTheirNote() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        i.candidateRespond("DECLINED", "Private reason");
        i.clearPersonalNotes();
        assertThat(i.getCandidateResponseNote()).isNull();
    }

    @Test
    void aResultCanOnlyBeRecordedOnceTheInterviewIsDoneAndCanBeReplaced() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        var r1 = RecAgencyInterviewResultRules.check(4, "YES", java.util.List.of(new RecAgencyInterviewResultRules.Criterion("Fit", 4)));
        assertThatThrownBy(() -> i.recordResult(r1, "Sam")).isInstanceOf(IllegalStateException.class);
        i.finish("DONE", "Went well");
        i.recordResult(r1, "Sam");
        assertThat(i.hasResult()).isTrue();
        assertThat(i.getResultRating()).isEqualTo(4);
        assertThat(i.getResultCriteria()).isEqualTo("4|Fit");
        i.recordResult(RecAgencyInterviewResultRules.check(2, "NO", null), "Thandi");
        assertThat(i.getResultRecommendation()).isEqualTo("NO");
        assertThat(i.getResultCriteria()).isNull();
        assertThat(i.getResultRecordedByName()).isEqualTo("Thandi");
    }

    @Test
    void erasingACandidateClearsTheirInterviewResult() {
        var i = interview(Instant.now().plus(Duration.ofDays(2)));
        i.finish("DONE", null);
        i.recordResult(RecAgencyInterviewResultRules.check(5, "STRONG_YES", null), "Sam");
        i.clearPersonalNotes();
        assertThat(i.hasResult()).isFalse();
        assertThat(i.getResultRecommendation()).isNull();
    }
}
