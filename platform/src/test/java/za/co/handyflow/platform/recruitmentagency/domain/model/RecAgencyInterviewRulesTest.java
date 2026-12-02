package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyInterviewRulesTest {

    private final Instant now = Instant.parse("2026-12-02T10:00:00Z");

    private RecAgencyInterview booked() {
        return RecAgencyInterview.book(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, "video", now.plus(Duration.ofDays(1)),
                null, "  https://meet.example/abc ", " ", null, "Thandi");
    }

    @Test
    void aBookingGetsSensibleDefaultsAndTidyText() {
        RecAgencyInterview i = booked();
        assertThat(i.getKind()).isEqualTo("VIDEO");
        assertThat(i.getRoundNumber()).isEqualTo(1);
        assertThat(i.getDurationMinutes()).isEqualTo(60);
        assertThat(i.getLocation()).isEqualTo("https://meet.example/abc");
        assertThat(i.getInterviewer()).isNull();
        assertThat(i.getStatus()).isEqualTo("SCHEDULED");
    }

    @Test
    void anUnknownTypeOrSillyLengthIsRefused() {
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkKind("teleport")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkMinutes(5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkMinutes(600)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkRound(11)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTimeInThePastIsRefusedButJustStartedIsAllowed() {
        RecAgencyInterviewRules.checkInFuture(now.minus(Duration.ofMinutes(10)), now);
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkInFuture(now.minus(Duration.ofHours(2)), now)).hasMessageContaining("passed");
        assertThatThrownBy(() -> RecAgencyInterviewRules.checkInFuture(null, now)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyABookedInterviewCanBeMovedOrClosed() {
        RecAgencyInterview i = booked();
        i.finish("DONE", " went well ");
        assertThat(i.getStatus()).isEqualTo("DONE");
        assertThat(i.getOutcomeNotes()).isEqualTo("went well");
        assertThatThrownBy(() -> i.reschedule(now.plus(Duration.ofDays(2)), null, null, null, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> i.finish("CANCELLED", null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rescheduleKeepsTheLengthUnlessChanged() {
        RecAgencyInterview i = booked();
        i.reschedule(now.plus(Duration.ofDays(3)), null, "phone", "Call 082 000 0000", "Sam");
        assertThat(i.getDurationMinutes()).isEqualTo(60);
        assertThat(i.getKind()).isEqualTo("PHONE");
        assertThat(i.getInterviewer()).isEqualTo("Sam");
    }

    @Test
    void erasureClearsWhatWasWrittenAboutThePerson() {
        RecAgencyInterview i = booked();
        i.finish("DONE", "Very nervous, mentioned her health");
        i.clearPersonalNotes();
        assertThat(i.getOutcomeNotes()).isNull();
        assertThat(i.getLocation()).isNull();
        assertThat(i.getStatus()).isEqualTo("DONE");
    }

    @Test
    void aMessageNeedsAChannelDirectionAndAShortNote() {
        UUID t = UUID.randomUUID();
        RecAgencyCandidateMessage m = RecAgencyCandidateMessage.log(t, UUID.randomUUID(), null, "whatsapp", "sent", "  Sent the interview address  ", null, null, "Thandi");
        assertThat(m.getChannel()).isEqualTo("WHATSAPP");
        assertThat(m.getDirection()).isEqualTo("SENT");
        assertThat(m.getSummary()).isEqualTo("Sent the interview address");
        assertThat(m.getOccurredAt()).isNotNull();
        assertThatThrownBy(() -> RecAgencyCandidateMessage.log(t, UUID.randomUUID(), null, "pigeon", "SENT", "x", null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyCandidateMessage.log(t, UUID.randomUUID(), null, "EMAIL", "sideways", "x", null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyCandidateMessage.log(t, UUID.randomUUID(), null, "EMAIL", "SENT", "   ", null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecAgencyCandidateMessage.log(t, UUID.randomUUID(), null, "EMAIL", "SENT", "a".repeat(2001), null, null, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
