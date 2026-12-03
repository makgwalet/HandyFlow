package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimelineRules.Event;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyTimelineRulesTest {

    private static Event at(String iso, String kind, String title) { return new Event(Instant.parse(iso), kind, title, null, null); }

    @Test
    void newestComesFirstAndUndatedEventsAreLeftOut() {
        List<Event> in = List.of(at("2026-01-01T08:00:00Z", "CANDIDATE", "Added"), at("2026-03-01T08:00:00Z", "MESSAGE", "Call"),
                new Event(null, "MESSAGE", "No time", null, null), at("2026-02-01T08:00:00Z", "INTERVIEW", "Round 1"));
        assertThat(RecAgencyTimelineRules.merge(in, 10)).extracting(Event::title).containsExactly("Call", "Round 1", "Added");
    }

    @Test
    void eventsAtTheSameMomentKeepASteadyOrder() {
        List<Event> in = List.of(at("2026-01-01T08:00:00Z", "PLACEMENT", "B"), at("2026-01-01T08:00:00Z", "APPLICATION", "A"));
        assertThat(RecAgencyTimelineRules.merge(in, 10)).extracting(Event::kind).containsExactly("APPLICATION", "PLACEMENT");
        assertThat(RecAgencyTimelineRules.merge(new ArrayList<>(in.reversed()), 10)).extracting(Event::kind).containsExactly("APPLICATION", "PLACEMENT");
    }

    @Test
    void theListIsCappedToTheNewest() {
        List<Event> in = new ArrayList<>();
        for (int d = 1; d <= 20; d++) in.add(at("2026-01-" + String.format("%02d", d) + "T08:00:00Z", "MESSAGE", "m" + d));
        List<Event> out = RecAgencyTimelineRules.merge(in, 5);
        assertThat(out).hasSize(5);
        assertThat(out.get(0).title()).isEqualTo("m20");
        assertThat(RecAgencyTimelineRules.merge(in, 0)).hasSize(20);
    }

    @Test
    void longTextIsShortenedAndBlankTextDropped() {
        assertThat(RecAgencyTimelineRules.brief("  a \n b  ")).isEqualTo("a b");
        assertThat(RecAgencyTimelineRules.brief("   ")).isNull();
        assertThat(RecAgencyTimelineRules.brief(null)).isNull();
        assertThat(RecAgencyTimelineRules.brief("x".repeat(500))).hasSize(RecAgencyTimelineRules.MAX_DETAIL).endsWith("…");
        assertThat(RecAgencyTimelineRules.stage("NO_SHOW")).isEqualTo("no show");
    }
}
