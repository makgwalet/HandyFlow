package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.document.PmDocModels;
import za.co.handyflow.platform.projects.application.internal.document.PmDocuments;
import za.co.handyflow.platform.projects.application.internal.document.PmLetterhead;
import za.co.handyflow.platform.projects.domain.model.*;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Prints the Projects PDFs: risk register, daily site diary, snag list and variation (change) order.
 *
 * <p>Layout lives in {@link PmDocuments} (pure Java, every value escaped); this class only loads the records, checks
 * they belong to the tenant AND to the project in the URL (so a member of one project cannot print another project's
 * diary or change order by swapping ids), and hands the page to the shared HTML-to-PDF renderer
 * ({@code documents/pm-document.html}). No iText or OpenPDF.
 */
@Service
@RequiredArgsConstructor
public class PmPdfService {

    static final String TEMPLATE = "pm-document";
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ProjectRepository              projectRepo;
    private final ProjectRiskRepository          riskRepo;
    private final SiteDiaryRepository            siteDiaryRepo;
    private final SnagItemRepository             snagItemRepo;
    private final ChangeOrderRepository          coRepo;
    private final ChangeOrderCostLineRepository  coLineRepo;
    private final ChangeOrderTaskRepository      coTaskRepo;
    private final ChangeOrderRevisionRepository  coRevisionRepo;
    private final ProjectTaskRepository          taskRepo;
    private final PmLetterhead                   letterhead;
    private final DocumentRenderer               renderer;
    private final Clock                          clock = Clock.system(SAST);

    // ── Risk register ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generateRiskRegister(UUID projectId) {
        UUID tenantId = tenantId();
        Project project = getProject(projectId, tenantId);
        List<PmDocModels.Risk> risks = riskRepo.findByProject(projectId).stream()
                .filter(r -> tenantId.equals(r.getTenantId()))
                .map(r -> new PmDocModels.Risk(r.getRiskNumber(), r.getTitle(), r.getDescription(), r.getCategory(),
                        r.getProbability(), r.getImpact(), r.getRating(), r.getStatus(), r.getMitigation(), r.getOwnerName(),
                        r.getReviewDate(), r.isOhsa(), r.getUpdatedAt()))
                .toList();
        var lh = letterhead.forTenant(TenantId.of(tenantId));
        return print(PmDocuments.riskRegister(lh.brand(), lh.company(), info(project), risks, now()));
    }

    // ── Site diary ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generateSiteDiary(UUID projectId, UUID diaryId) {
        UUID tenantId = tenantId();
        Project project = getProject(projectId, tenantId);
        SiteDiary d = siteDiaryRepo.findByTenantAndId(tenantId, diaryId)
                .filter(x -> projectId.equals(x.getProjectId()))
                .orElseThrow(() -> notFound("Site diary"));
        PmDocModels.Diary diary = new PmDocModels.Diary(d.getDiaryDate(), d.getWeather(), d.getTempCelsius(),
                d.getWorkersPresent(), d.getWorkersPlanned(), d.getWorkDescription(), d.getProgressNotes(), d.getIssues(),
                d.getIncidents(), d.getToolboxTopic(), d.getEquipmentNotes(), d.getVisitorNames(), d.getSubmittedByName(),
                d.getCreatedAt(), d.getUpdatedAt(), d.getLostHours(), d.getDelayCause(), d.getLabourByTrade(),
                d.getDeliveries(), d.getInstructions());
        var lh = letterhead.forTenant(TenantId.of(tenantId));
        return print(PmDocuments.siteDiary(lh.brand(), lh.company(), info(project), diary, now()));
    }

    // ── Snag list ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generateSnagList(UUID projectId) {
        UUID tenantId = tenantId();
        Project project = getProject(projectId, tenantId);
        List<PmDocModels.Snag> snags = snagItemRepo.findByProject(projectId).stream()
                .filter(s -> tenantId.equals(s.getTenantId()))
                .map(s -> new PmDocModels.Snag(s.getSnagNumber(), s.getTitle(), s.getDescription(), s.getLocation(),
                        s.getSeverity(), s.getStatus(), s.getAssignedToName(), s.getDueDate(),
                        s.getPhotoUrls() == null ? 0 : s.getPhotoUrls().size(), s.getResolvedAt(), s.getCreatedAt()))
                .toList();
        var lh = letterhead.forTenant(TenantId.of(tenantId));
        return print(PmDocuments.snagList(lh.brand(), lh.company(), info(project), snags, now()));
    }

    // ── Variation order ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generateChangeOrder(UUID projectId, UUID coId) {
        UUID tenantId = tenantId();
        Project project = getProject(projectId, tenantId);
        ChangeOrder co = coRepo.findByTenantAndId(tenantId, coId)
                .filter(c -> projectId.equals(c.getProjectId()))
                .orElseThrow(() -> notFound("Change order"));

        // The client copy shows the price only. Our cost lines and markup stay inside the company.
        List<PmDocModels.CostLine> lines = List.of();
        List<PmDocModels.TaskDelay> delays = coTaskRepo.findByChangeOrder(coId).stream()
                .map(t -> {
                    ProjectTask task = taskRepo.findByTenantAndId(tenantId, t.getTaskId()).orElse(null);
                    return new PmDocModels.TaskDelay(task == null ? null : task.getTaskNumber(),
                            task == null ? "Activity no longer on the programme" : task.getTitle(), t.getDelayDays());
                })
                .toList();
        // The originator's name is kept on each submitted revision; the first one is the person who raised it.
        String raisedBy = coRevisionRepo.findByChangeOrder(coId).stream()
                .filter(r -> r.getSubmittedByName() != null)
                .min(Comparator.comparingInt(ChangeOrderRevision::getRevision))
                .map(ChangeOrderRevision::getSubmittedByName)
                .orElse(null);

        PmDocModels.ChangeOrder doc = new PmDocModels.ChangeOrder(co.getChangeNumber(), co.getRevision(), co.getTitle(),
                co.getDescription(), co.getReason(), co.getStatus(), co.effectivePrice(), co.getScheduleImpact(),
                co.getScopeImpact(), co.getRiskImpact(), co.getProcurementImpact(), lines, delays, raisedBy,
                co.getCreatedAt(), co.getSubmittedAt(), co.getApprovedByName(), co.getApprovedAt(),
                co.getRejectionReason(), co.getRejectedAt(), co.getWithdrawnReason(), co.getWithdrawnAt(),
                co.getClientApprovedAt(), co.getClientDisputedAt(), co.getClientDisputeReason(),
                co.getClientDisputeResolvedAt(), co.getClientDisputeResolution(), co.getBaselineVersion());
        var lh = letterhead.forTenant(TenantId.of(tenantId));
        return print(PmDocuments.changeOrder(lh.brand(), lh.company(), info(project), doc, now()));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private byte[] print(String html) {
        return renderer.pdf(TEMPLATE, Map.of("html", html));
    }

    static PmDocModels.ProjectInfo info(Project p) {
        return new PmDocModels.ProjectInfo(p.getProjectNumber(), p.getName(), p.getClientName(), p.getSiteAddress(),
                contractLine(p), p.getProjectManagerName(), p.getStatus() == null ? null : p.getStatus().name(),
                p.getStartDate(), p.getEndDate(), p.getContractValue());
    }

    /** "JBCC PBA · ref 123": the form of contract the project is on, then the reference. Either may be missing. */
    static String contractLine(Project p) {
        return ContractFormRules.line(p.getContractType(), p.getContractRef());
    }

    private Project getProject(UUID projectId, UUID tenantId) {
        return projectRepo.findByTenantAndId(tenantId, projectId).orElseThrow(() -> notFound("Project"));
    }

    private ZonedDateTime now() { return ZonedDateTime.now(clock); }

    private static UUID tenantId() {
        return UUID.fromString(TenantContext.getTenantId());
    }

    private static HandyFlowException notFound(String what) {
        return new HandyFlowException(what + " not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
}
