package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.domain.model.SafetyAction;
import za.co.handyflow.platform.projects.domain.model.SafetyIncident;
import za.co.handyflow.platform.projects.domain.model.ToolboxTalk;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.projects.dto.SafetyDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/** Incidents, corrective actions and toolbox talks for one project. Closing an incident follows {@link SafetyRules#closeProblem}. */
@Service
@RequiredArgsConstructor
public class ProjectSafetyService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ProjectRepository projects;
    private final ProjectActivityService activity;
    private final SafetyIncidentRepository incidents;
    private final SafetyActionRepository actions;
    private final ToolboxTalkRepository talks;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        List<SafetyIncident> list = incidents.findByProject(tenant.getValue(), projectId);
        Map<UUID, List<SafetyAction>> byIncident = list.isEmpty() ? Map.of()
                : actions.findByIncidents(list.stream().map(SafetyIncident::getId).toList()).stream().collect(Collectors.groupingBy(SafetyAction::getIncidentId));
        List<IncidentView> views = list.stream().map(i -> IncidentView.of(i, byIncident.getOrDefault(i.getId(), List.of()))).toList();
        List<TalkView> talkViews = talks.findByProject(tenant.getValue(), projectId).stream().map(TalkView::of).toList();
        LocalDate today = LocalDate.now(SAST);
        int lostTime = (int) list.stream().filter(i -> "LOST_TIME".equals(i.getIncidentType()) || "FATALITY".equals(i.getIncidentType())).count();
        Summary s = new Summary(list.size(), (int) list.stream().filter(i -> !"CLOSED".equals(i.getStatus())).count(),
                (int) list.stream().filter(i -> "NEAR_MISS".equals(i.getIncidentType())).count(), lostTime,
                list.stream().mapToInt(SafetyIncident::getDaysLost).sum(),
                (int) list.stream().filter(i -> i.isReportable() && i.getReportedOn() == null).count(),
                SafetyRules.daysSinceLostTime(list.stream().map(i -> new SafetyRules.LostTime(i.getIncidentType(), i.getOccurredOn())).toList(), today),
                (int) talkViews.stream().filter(t -> !t.talkDate().isBefore(today.minusDays(30))).count(),
                views.stream().mapToInt(IncidentView::openActions).sum());
        return new Overview(s, views, talkViews);
    }

    @Transactional
    public IncidentView create(TenantId tenant, UUID projectId, IncidentRequest req, UUID by, String byName) {
        requireProject(tenant, projectId);
        SafetyIncident i = SafetyIncident.create(tenant.getValue(), projectId, incidents.maxNumber(projectId) + 1, by, byName);
        apply(i, req);
        incidents.save(i);
        activity.note(tenant.getValue(), projectId, "SAFETY_INCIDENT", String.format("INC-%03d recorded: ", i.getIncidentNumber()) + i.getIncidentType().toLowerCase().replace('_', ' '));
        return view(i);
    }

    @Transactional
    public IncidentView update(TenantId tenant, UUID projectId, UUID incidentId, IncidentRequest req) {
        requireProject(tenant, projectId);
        SafetyIncident i = own(tenant, projectId, incidentId);
        if ("CLOSED".equals(i.getStatus())) throw conflict("A closed incident cannot be changed", "INCIDENT_CLOSED");
        apply(i, req);
        incidents.save(i);
        return view(i);
    }

    @Transactional
    public IncidentView investigate(TenantId tenant, UUID projectId, UUID incidentId) {
        requireProject(tenant, projectId);
        SafetyIncident i = own(tenant, projectId, incidentId);
        if (!"OPEN".equals(i.getStatus())) throw conflict("Only an open incident can move to investigating", "BAD_STATE");
        i.investigate();
        incidents.save(i);
        return view(i);
    }

    @Transactional
    public IncidentView close(TenantId tenant, UUID projectId, UUID incidentId, String byName) {
        requireProject(tenant, projectId);
        own(tenant, projectId, incidentId);
        SafetyIncident i = incidents.findByTenantAndIdForUpdate(tenant.getValue(), incidentId).orElseThrow();
        int open = (int) actions.findByIncident(incidentId).stream().filter(a -> a.getDoneOn() == null).count();
        String why = SafetyRules.closeProblem(i.getStatus(), i.getRootCause(), open, i.isReportable(), i.getReportedOn());
        if (why != null) throw conflict(why, "CANNOT_CLOSE");
        i.close(byName);
        incidents.save(i);
        activity.note(tenant.getValue(), projectId, "SAFETY_INCIDENT_CLOSED", String.format("INC-%03d closed", i.getIncidentNumber()));
        return view(i);
    }

    @Transactional
    public IncidentView addAction(TenantId tenant, UUID projectId, UUID incidentId, ActionRequest req) {
        requireProject(tenant, projectId);
        SafetyIncident i = own(tenant, projectId, incidentId);
        if ("CLOSED".equals(i.getStatus())) throw conflict("A closed incident cannot take new actions", "INCIDENT_CLOSED");
        actions.save(SafetyAction.create(tenant.getValue(), incidentId, req.description().trim(), blankToNull(req.assignedToName()), req.dueDate()));
        return view(i);
    }

    @Transactional
    public IncidentView setActionDone(TenantId tenant, UUID projectId, UUID incidentId, UUID actionId, boolean done) {
        requireProject(tenant, projectId);
        SafetyIncident i = own(tenant, projectId, incidentId);
        if ("CLOSED".equals(i.getStatus())) throw conflict("A closed incident cannot be changed", "INCIDENT_CLOSED");
        SafetyAction a = actions.findById(actionId).filter(x -> x.getIncidentId().equals(incidentId)).orElseThrow(() -> notFound("Action not found"));
        if (done) a.markDone(LocalDate.now(SAST)); else a.reopen();
        actions.save(a);
        return view(i);
    }

    @Transactional
    public TalkView addTalk(TenantId tenant, UUID projectId, TalkRequest req, String byName) {
        requireProject(tenant, projectId);
        int count = SafetyRules.attendeeNames(req.attendees()).size();
        return TalkView.of(talks.save(ToolboxTalk.create(tenant.getValue(), projectId, req.talkDate(), req.topic().trim(), blankToNull(req.presenter()),
                blankToNull(req.attendees()), count, blankToNull(req.notes()), byName)));
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private void apply(SafetyIncident i, IncidentRequest r) {
        String type = r.incidentType();
        int days = r.daysLost() == null ? 0 : r.daysLost();
        String why = SafetyRules.fieldsProblem(type, days, SafetyRules.involvesPerson(type), r.injuredName());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INCIDENT_INVALID");
        boolean reportable = r.reportable() != null ? r.reportable() : SafetyRules.reportableSuggested(type, days);
        i.record(type, r.occurredOn(), r.occurredTime(), blankToNull(r.location()), r.description().trim(), blankToNull(r.injuredName()),
                blankToNull(r.injuredCompany()), blankToNull(r.immediateAction()), days, reportable, r.reportedOn(), blankToNull(r.reportReference()),
                blankToNull(r.rootCause()));
    }

    private IncidentView view(SafetyIncident i) { return IncidentView.of(i, actions.findByIncident(i.getId())); }

    private void requireProject(TenantId tenant, UUID projectId) {
        projects.findByTenantAndId(tenant.getValue(), projectId).orElseThrow(() -> notFound("Project not found"));
    }

    private SafetyIncident own(TenantId tenant, UUID projectId, UUID id) {
        return incidents.findByTenantAndId(tenant.getValue(), id).filter(i -> projectId.equals(i.getProjectId())).orElseThrow(() -> notFound("Incident not found"));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException notFound(String m) { return new HandyFlowException(m, HttpStatus.NOT_FOUND, "NOT_FOUND"); }
    private static HandyFlowException conflict(String m, String code) { return new HandyFlowException(m, HttpStatus.CONFLICT, code); }
}
