package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.domain.model.SiteInduction;
import za.co.handyflow.platform.projects.domain.model.WorkPermit;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.SiteInductionRepository;
import za.co.handyflow.platform.projects.domain.repository.WorkPermitRepository;
import za.co.handyflow.platform.projects.dto.PermitDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Permits to work and site inductions for one project. The rules are in {@link PermitRules}. */
@Service
@RequiredArgsConstructor
public class ProjectPermitService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ProjectRepository projects;
    private final ProjectActivityService activity;
    private final WorkPermitRepository permits;
    private final SiteInductionRepository inductions;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        LocalDate today = LocalDate.now(SAST);
        List<PermitView> p = permits.findByProject(tenant.getValue(), projectId).stream().map(x -> PermitView.of(x, today)).toList();
        List<InductionView> i = inductions.findByProject(tenant.getValue(), projectId).stream().map(x -> InductionView.of(x, today)).toList();
        Summary s = new Summary((int) p.stream().filter(x -> "ACTIVE".equals(x.state())).count(), (int) p.stream().filter(x -> "EXPIRED".equals(x.state())).count(),
                (int) i.stream().map(x -> x.personName().trim().toLowerCase()).distinct().count(),
                (int) i.stream().filter(x -> "EXPIRING".equals(x.state())).count(), (int) i.stream().filter(x -> "EXPIRED".equals(x.state())).count());
        return new Overview(s, p, i);
    }

    @Transactional
    public PermitView issue(TenantId tenant, UUID projectId, PermitRequest r, String byName) {
        requireProject(tenant, projectId);
        String why = PermitRules.permitProblem(r.permitType(), r.validFrom(), r.validUntil(), r.holderName());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "PERMIT_INVALID");
        WorkPermit p = permits.save(WorkPermit.issue(tenant.getValue(), projectId, permits.maxNumber(projectId) + 1, r.permitType(), r.description().trim(),
                blank(r.location()), r.holderName().trim(), blank(r.holderCompany()), blank(r.precautions()), r.validFrom(), r.validUntil(), byName));
        activity.note(tenant.getValue(), projectId, "SAFETY_PERMIT", String.format("PTW-%03d issued to ", p.getPermitNumber()) + p.getHolderName());
        return PermitView.of(p, LocalDate.now(SAST));
    }

    @Transactional
    public PermitView finish(TenantId tenant, UUID projectId, UUID permitId, boolean cancel, String note, String byName) {
        requireProject(tenant, projectId);
        WorkPermit p = permits.findForUpdate(tenant.getValue(), projectId, permitId)
                .orElseThrow(() -> new HandyFlowException("Permit not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        String why = PermitRules.closeProblem(p.getStatus());
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "BAD_STATE");
        LocalDate today = LocalDate.now(SAST);
        p.finish(cancel, today, byName, blank(note));
        permits.save(p);
        activity.note(tenant.getValue(), projectId, "SAFETY_PERMIT", String.format("PTW-%03d ", p.getPermitNumber()) + (cancel ? "cancelled" : "closed"));
        return PermitView.of(p, today);
    }

    @Transactional
    public InductionView induct(TenantId tenant, UUID projectId, InductionRequest r, String byName) {
        requireProject(tenant, projectId);
        String why = PermitRules.inductionProblem(r.personName(), r.inductedOn(), r.validUntil());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "INDUCTION_INVALID");
        SiteInduction s = inductions.save(SiteInduction.create(tenant.getValue(), projectId, r.personName().trim(), blank(r.company()), r.inductedOn(),
                r.validUntil(), blank(r.topics()), byName));
        return InductionView.of(s, LocalDate.now(SAST));
    }

    private void requireProject(TenantId tenant, UUID projectId) {
        projects.findByTenantAndId(tenant.getValue(), projectId).orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
