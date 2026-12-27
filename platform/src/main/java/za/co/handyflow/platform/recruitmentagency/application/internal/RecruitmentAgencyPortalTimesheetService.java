package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.PortalTimesheetDtos.PortalTimesheet;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;

import java.util.*;

/**
 * A client confirms or disputes the hours a temp worked, through the client portal. The tenant comes from the client's grant, never
 * from the request, and a week is only reachable when its assignment belongs to the client the grant is for. The agency still
 * approves the week: a confirmation is evidence for it, and a dispute stops approval until the hours are corrected.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyPortalTimesheetService {

    private final RecPortalAccessGrantRepository grants;
    private final RecAgencyTempAssignmentRepository assignments;
    private final RecAgencyTimesheetRepository timesheets;
    private final RecAgencyCandidateRepository candidates;
    private final PortalUserRepository portalUsers;

    /** Weeks waiting for approval for this client, oldest first. */
    @Transactional(readOnly = true)
    public List<PortalTimesheet> pending(UUID portalUserId, UUID clientId) {
        RecPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        Map<UUID, RecAgencyTempAssignment> mine = new HashMap<>();
        for (RecAgencyTempAssignment a : assignments.findForTenant(grant.getTenantId(), "")) {
            if (a.getClientId().equals(clientId)) mine.put(a.getId(), a);
        }
        Map<UUID, String> names = new HashMap<>();
        for (RecAgencyCandidate c : candidates.findAllForTenant(grant.getTenantId())) names.put(c.getId(), c.getFullName());
        List<PortalTimesheet> out = new ArrayList<>();
        for (RecAgencyTimesheet t : timesheets.findByStatus(grant.getTenantId(), RecAgencyTempRules.SUBMITTED)) {
            RecAgencyTempAssignment a = mine.get(t.getAssignmentId());
            if (a == null) continue;
            out.add(toPortal(t, a, names.getOrDefault(a.getCandidateId(), "Temp")));
        }
        return out;
    }

    @Transactional
    public PortalTimesheet confirm(UUID portalUserId, UUID clientId, UUID timesheetId) {
        RecPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        RecAgencyTimesheet t = ownWeek(grant, clientId, timesheetId);
        t.clientConfirm(nameOf(portalUserId, grant));
        timesheets.save(t);
        return view(grant, t);
    }

    @Transactional
    public PortalTimesheet dispute(UUID portalUserId, UUID clientId, UUID timesheetId, String comment) {
        RecPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        RecAgencyTimesheet t = ownWeek(grant, clientId, timesheetId);
        t.clientDispute(nameOf(portalUserId, grant), comment);
        timesheets.save(t);
        return view(grant, t);
    }

    private RecPortalAccessGrant requireAccess(UUID portalUserId, UUID clientId) {
        return TenantSession.enter(grants.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS")), RecPortalAccessGrant::getTenantId);
    }

    /** The week, only if its assignment belongs to this client in the grant's tenant; anything else looks like it does not exist. */
    private RecAgencyTimesheet ownWeek(RecPortalAccessGrant grant, UUID clientId, UUID timesheetId) {
        RecAgencyTimesheet t = timesheets.findById(timesheetId).filter(x -> x.getTenantId().equals(grant.getTenantId()))
                .orElseThrow(this::notFound);
        assignments.findByTenantAndId(grant.getTenantId(), t.getAssignmentId()).filter(a -> a.getClientId().equals(clientId))
                .orElseThrow(this::notFound);
        return t;
    }

    private PortalTimesheet view(RecPortalAccessGrant grant, RecAgencyTimesheet t) {
        RecAgencyTempAssignment a = assignments.findByTenantAndId(grant.getTenantId(), t.getAssignmentId()).orElseThrow(this::notFound);
        String name = candidates.findById(a.getCandidateId()).map(RecAgencyCandidate::getFullName).orElse("Temp");
        return toPortal(t, a, name);
    }

    private PortalTimesheet toPortal(RecAgencyTimesheet t, RecAgencyTempAssignment a, String candidateName) {
        return new PortalTimesheet(t.getId(), candidateName, a.getRoleTitle(), t.getWeekStart(), t.hours(), RecAgencyTempRules.total(t.hours()),
                t.getNotes(), t.getSubmittedAt(), t.getClientResponse(), t.getClientResponseAt(), t.getClientComment());
    }

    private String nameOf(UUID portalUserId, RecPortalAccessGrant grant) {
        return portalUsers.findById(portalUserId).map(u -> u.getFullName() != null && !u.getFullName().isBlank() ? u.getFullName() : u.getEmail())
                .orElse(grant.getInviteEmail());
    }

    private HandyFlowException notFound() {
        return new HandyFlowException("Timesheet not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
}
