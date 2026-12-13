package za.co.handyflow.platform.projects.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.projects.domain.model.SafetyAction;
import za.co.handyflow.platform.projects.domain.model.SafetyIncident;
import za.co.handyflow.platform.projects.domain.model.ToolboxTalk;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for the health and safety register. */
public final class SafetyDtos {
    private SafetyDtos() {}

    public record IncidentRequest(@NotBlank String incidentType, @NotNull LocalDate occurredOn, LocalTime occurredTime, @Size(max = 200) String location,
                                  @NotBlank @Size(max = 8000) String description, @Size(max = 200) String injuredName, @Size(max = 200) String injuredCompany,
                                  @Size(max = 4000) String immediateAction, @PositiveOrZero Integer daysLost, Boolean reportable, LocalDate reportedOn,
                                  @Size(max = 100) String reportReference, @Size(max = 4000) String rootCause) {}

    public record ActionRequest(@NotBlank @Size(max = 500) String description, @Size(max = 200) String assignedToName, LocalDate dueDate) {}

    public record TalkRequest(@NotNull LocalDate talkDate, @NotBlank @Size(max = 300) String topic, @Size(max = 200) String presenter,
                              @Size(max = 8000) String attendees, @Size(max = 4000) String notes) {}

    public record ActionView(UUID id, String description, String assignedToName, LocalDate dueDate, LocalDate doneOn) {
        public static ActionView of(SafetyAction a) { return new ActionView(a.getId(), a.getDescription(), a.getAssignedToName(), a.getDueDate(), a.getDoneOn()); }
    }

    public record IncidentView(UUID id, int incidentNumber, String label, String incidentType, LocalDate occurredOn, LocalTime occurredTime, String location,
                               String description, String injuredName, String injuredCompany, String immediateAction, int daysLost, boolean reportable,
                               LocalDate reportedOn, String reportReference, String rootCause, String status, Instant closedAt, String closedByName,
                               String createdByName, List<ActionView> actions, int openActions) {
        public static IncidentView of(SafetyIncident i, List<SafetyAction> actions) {
            List<ActionView> av = actions.stream().map(ActionView::of).toList();
            return new IncidentView(i.getId(), i.getIncidentNumber(), String.format("INC-%03d", i.getIncidentNumber()), i.getIncidentType(), i.getOccurredOn(),
                    i.getOccurredTime(), i.getLocation(), i.getDescription(), i.getInjuredName(), i.getInjuredCompany(), i.getImmediateAction(), i.getDaysLost(),
                    i.isReportable(), i.getReportedOn(), i.getReportReference(), i.getRootCause(), i.getStatus(), i.getClosedAt(), i.getClosedByName(),
                    i.getCreatedByName(), av, (int) av.stream().filter(a -> a.doneOn() == null).count());
        }
    }

    public record TalkView(UUID id, LocalDate talkDate, String topic, String presenter, String attendees, int attendeeCount, String notes, String createdByName) {
        public static TalkView of(ToolboxTalk t) {
            return new TalkView(t.getId(), t.getTalkDate(), t.getTopic(), t.getPresenter(), t.getAttendees(), t.getAttendeeCount(), t.getNotes(), t.getCreatedByName());
        }
    }

    /** Headline figures for the Safety tab. {@code daysSinceLostTime} is null when there has never been a lost-time injury or fatality. */
    public record Summary(int incidents, int open, int nearMisses, int lostTime, int totalDaysLost, int reportableNotReported, Integer daysSinceLostTime,
                          int talksLast30Days, int openActions) {}

    public record Overview(Summary summary, List<IncidentView> incidents, List<TalkView> talks) {}
}
