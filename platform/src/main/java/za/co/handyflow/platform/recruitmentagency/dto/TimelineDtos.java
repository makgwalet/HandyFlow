package za.co.handyflow.platform.recruitmentagency.dto;

import java.time.Instant;
import java.util.List;

public final class TimelineDtos {
    private TimelineDtos() {}

    public record TimelineEvent(Instant at, String kind, String title, String detail, String roleTitle) {}

    /** {@code total} is how many events there are; {@code events} may be fewer when the list was capped. */
    public record TimelineResponse(List<TimelineEvent> events, int total) {}
}
