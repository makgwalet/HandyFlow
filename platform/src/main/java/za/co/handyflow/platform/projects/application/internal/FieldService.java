package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.model.SiteDiary;
import za.co.handyflow.platform.projects.domain.model.SnagItem;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.SiteDiaryRepository;
import za.co.handyflow.platform.projects.domain.repository.SnagItemRepository;
import za.co.handyflow.platform.projects.dto.CreateSiteDiaryRequest;
import za.co.handyflow.platform.projects.dto.CreateSnagRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;


@Slf4j
@Service
@RequiredArgsConstructor
public class FieldService {

    private final SiteDiaryRepository       siteDiaryRepo;
    private final SnagItemRepository        snagRepo;
    private final ProjectRepository         projectRepo;
    private final SequenceService           sequenceService;
    private final ProjectReferenceValidator referenceValidator;

    // ── Site Diaries ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SiteDiary> getDiaries(TenantId tenantId, UUID projectId) {
        verifyProject(tenantId, projectId);
        return siteDiaryRepo.findByProject(projectId);
    }

    @Transactional
    public SiteDiary createDiary(TenantId tenantId, UUID projectId,
                                 CreateSiteDiaryRequest req,
                                 UUID submittedBy, String submittedByName) {
        requireSiteOpen(tenantId, projectId);
        requireRichDiaryValid(req);

        // DB constraint uq_diary_date enforces uniqueness; this gives a readable 409.
        siteDiaryRepo.findByProjectAndDate(projectId, req.diaryDate())
                .ifPresent(existing -> {
                    throw new HandyFlowException(
                            "A site diary already exists for " + req.diaryDate(),
                            HttpStatus.CONFLICT, "CONFLICT");
                });

        SiteDiary diary = SiteDiary.create(
                tenantId.getValue(), projectId, req.diaryDate(),
                req.weather(), req.tempCelsius(),
                req.workersPresent(), req.workersPlanned(),
                req.workDescription(), req.progressNotes(), req.issues(),
                req.toolboxTopic(), req.equipmentNotes(), req.incidents(),
                req.visitorNames(), submittedBy, submittedByName);
        diary.setRich(req.lostHours(), req.delayCause(), req.labourByTrade(), req.deliveries(), req.instructions());
        return siteDiaryRepo.save(diary);
    }

    @Transactional
    public SiteDiary updateDiary(TenantId tenantId, UUID diaryId,
                                 CreateSiteDiaryRequest req) {
        SiteDiary diary = siteDiaryRepo.findByTenantAndId(tenantId.getValue(), diaryId)
                .orElseThrow(() -> notFound("Site diary"));
        requireSiteOpen(tenantId, diary.getProjectId());
        requireRichDiaryValid(req);
        if (req.weather()         != null) diary.setWeather(req.weather());
        if (req.workDescription() != null) diary.setWorkDescription(req.workDescription());
        if (req.progressNotes()   != null) diary.setProgressNotes(req.progressNotes());
        if (req.issues()          != null) diary.setIssues(req.issues());
        if (req.incidents()       != null) diary.setIncidents(req.incidents());
        if (req.toolboxTopic()    != null) diary.setToolboxTopic(req.toolboxTopic());
        if (req.equipmentNotes()  != null) diary.setEquipmentNotes(req.equipmentNotes());
        diary.setWorkersPresent(req.workersPresent());
        // The richer fields: not sent = unchanged; empty = cleared.
        diary.setRich(req.lostHours(), req.delayCause(), req.labourByTrade(), req.deliveries(), req.instructions());
        return siteDiaryRepo.save(diary);
    }

    private static void requireRichDiaryValid(CreateSiteDiaryRequest req) {
        String why = DiaryRules.delayProblem(req.lostHours(), req.delayCause());
        if (why == null) why = DiaryRules.tradeProblem(req.labourByTrade());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "DIARY_INVALID");
    }

    // ── Snag Items ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SnagItem> getSnags(TenantId tenantId, UUID projectId, boolean openOnly) {
        verifyProject(tenantId, projectId);
        return openOnly
                ? snagRepo.findOpenByProject(projectId)
                : snagRepo.findByProject(projectId);
    }

    /** Portal-safe variant — see class Javadoc. */
    @Transactional(readOnly = true)
    public List<SnagItem> getSnagsForPortal(Project resolvedProject, boolean openOnly) {
        return openOnly
                ? snagRepo.findOpenByProject(resolvedProject.getId())
                : snagRepo.findByProject(resolvedProject.getId());
    }

    @Transactional
    public SnagItem createSnag(TenantId tenantId, UUID projectId,
                               CreateSnagRequest req, UUID createdBy) {
        requireSiteOpen(tenantId, projectId);
        referenceValidator.requireTaskInProject(tenantId, projectId, req.taskId());

        String number = sequenceService.nextSnagNumber(tenantId.getValue(), projectId);
        SnagItem snag = SnagItem.create(
                tenantId.getValue(), projectId, req.taskId(), number,
                req.title(), req.description(), req.location(), req.severity(),
                req.assignedTo(), req.assignedToName(), req.dueDate(), createdBy);
        return snagRepo.save(snag);
    }

    @Transactional
    public SnagItem updateSnagStatus(TenantId tenantId, UUID snagId,
                                     String action, UUID resolvedBy) {
        SnagItem snag = snagRepo.findByTenantAndId(tenantId.getValue(), snagId)
                .orElseThrow(() -> notFound("Snag item"));
        requireSiteOpen(tenantId, snag.getProjectId());
        String problem = SnagRules.actionProblem(snag.getStatus(), action);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SNAG_TRANSITION_NOT_ALLOWED");
        switch (action.trim().toUpperCase()) {
            case "START"   -> snag.startWork();
            case "RESOLVE" -> snag.resolve(resolvedBy);
            case "REJECT"  -> snag.reject();
            default -> throw new HandyFlowException(
                    "Unknown snag action: " + action, HttpStatus.BAD_REQUEST, "BAD_REQUEST");
        }
        return snagRepo.save(snag);
    }

    @Transactional
    public SnagItem addSnagPhoto(TenantId tenantId, UUID snagId, String photoUrl) {
        SnagItem snag = snagRepo.findByTenantAndId(tenantId.getValue(), snagId)
                .orElseThrow(() -> notFound("Snag item"));
        requireSiteOpen(tenantId, snag.getProjectId());
        String problem = SnagRules.photoProblem(photoUrl, snag.getPhotoUrls() == null ? 0 : snag.getPhotoUrls().size());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "SNAG_PHOTO_INVALID");
        snag.addPhoto(photoUrl.trim());
        return snagRepo.save(snag);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Diaries and snags are the site record: they stay open after completion (snagging) but not once the project is closed. */
    private void requireSiteOpen(TenantId tenantId, UUID projectId) {
        ProjectEditRules.requireSiteRecordsOpen(projectRepo.findByTenantAndId(tenantId.getValue(), projectId)
                .orElseThrow(() -> notFound("Project")).getStatus());
    }

    private void verifyProject(TenantId tenantId, UUID projectId) {
        projectRepo.findByTenantAndId(tenantId.getValue(), projectId)
                .orElseThrow(() -> notFound("Project"));
    }

    private HandyFlowException notFound(String entity) {
        return new HandyFlowException(entity + " not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
}