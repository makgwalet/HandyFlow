package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyAssessmentRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.AssessmentDtos.*;
import za.co.handyflow.platform.recruitmentagency.dto.CvDownload;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Assessments of a candidate: skills tests, psychometrics, reference and background checks, with the result and the result file. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyAssessmentService {

    static final String SOURCE_MODULE = "recruitmentagency";
    static final String ENTITY_TYPE = "CandidateAssessment";
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final RecAgencyAssessmentRepository assessmentRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final EvidenceFacade evidenceFacade;

    @Transactional(readOnly = true)
    public List<AssessmentResponse> list(TenantId tenantId, UUID candidateId) {
        findCandidate(tenantId.getValue(), candidateId);
        Map<UUID, String> roles = new HashMap<>();
        List<AssessmentResponse> out = new ArrayList<>();
        for (RecAgencyAssessment a : assessmentRepo.findForCandidate(tenantId.getValue(), candidateId)) out.add(toResponse(a, roles));
        return out;
    }

    @Transactional
    public AssessmentResponse create(TenantId tenantId, UUID candidateId, AssessmentRequest req, UUID userId, String userName) {
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate candidate = findCandidate(tenant, candidateId);
        if ("ERASED".equals(candidate.getStatus())) throw new IllegalStateException("This candidate's details have been erased");
        checkRole(tenant, req.requisitionId());
        RecAgencyAssessment a = RecAgencyAssessment.record(tenant, candidateId, req.requisitionId(), clean(req), userId, userName);
        assessmentRepo.save(a);
        return toResponse(a, new HashMap<>());
    }

    @Transactional
    public AssessmentResponse update(TenantId tenantId, UUID id, AssessmentRequest req) {
        UUID tenant = tenantId.getValue();
        RecAgencyAssessment a = find(tenant, id);
        checkRole(tenant, req.requisitionId());
        a.update(req.requisitionId(), clean(req));
        assessmentRepo.save(a);
        return toResponse(a, new HashMap<>());
    }

    /** Attaches the result file (the report, the certificate, the signed reference). A new file replaces the old one in the record; the old stays in Evidence. */
    @Transactional
    public AssessmentResponse uploadFile(TenantId tenantId, UUID id, MultipartFile file, UUID userId, String userName) {
        RecAgencyAssessment a = find(tenantId.getValue(), id);
        RecAgencyAssessmentRules.checkFile(file == null ? null : file.getOriginalFilename(), file == null ? 0 : file.getSize());
        EvidenceResponse evidence = evidenceFacade.attach(tenantId, file, "ASSESSMENT_RESULT", SOURCE_MODULE, ENTITY_TYPE, a.getId(), null, userId, userName);
        a.attachFile(evidence.id(), evidence.fileName());
        assessmentRepo.save(a);
        return toResponse(a, new HashMap<>());
    }

    @Transactional(readOnly = true)
    public CvDownload downloadFile(TenantId tenantId, UUID id) {
        RecAgencyAssessment a = find(tenantId.getValue(), id);
        if (a.getFileEvidenceId() == null) throw new HandyFlowException("No file has been uploaded for this assessment", HttpStatus.NOT_FOUND, "NO_FILE");
        var file = evidenceFacade.downloadScoped(tenantId, SOURCE_MODULE, ENTITY_TYPE, a.getFileEvidenceId());
        return new CvDownload(file.content(), file.fileName(), file.contentType());
    }

    /** For erasure: clears what was written about the person on each assessment and removes the files. Returns how many were cleared. */
    @Transactional
    public int eraseFor(TenantId tenantId, UUID candidateId) {
        int n = 0;
        for (RecAgencyAssessment a : assessmentRepo.findForCandidate(tenantId.getValue(), candidateId)) {
            UUID evidence = a.getFileEvidenceId();
            a.clearPersonalDetails();
            assessmentRepo.save(a);
            n++;
            if (evidence != null) {
                try {
                    evidenceFacade.detachScoped(tenantId, SOURCE_MODULE, ENTITY_TYPE, evidence);
                } catch (Exception e) {
                    log.error("Erased candidate={} but could not remove assessment file evidence={}: {}", candidateId, evidence, e.getMessage(), e);
                }
            }
        }
        return n;
    }

    private RecAgencyAssessmentRules.Clean clean(AssessmentRequest r) {
        return RecAgencyAssessmentRules.check(r.kind(), r.title(), r.provider(), r.assessedOn(), r.status(), r.result(), r.score(), r.maxScore(),
                r.notes(), LocalDate.now(SAST));
    }

    private void checkRole(UUID tenant, UUID requisitionId) {
        if (requisitionId != null && requisitionRepo.findByTenantAndId(tenant, requisitionId).isEmpty()) {
            throw new ResourceNotFoundException("Requisition", requisitionId.toString());
        }
    }

    private RecAgencyAssessment find(UUID tenant, UUID id) {
        return assessmentRepo.findByTenantAndId(tenant, id).orElseThrow(() -> new ResourceNotFoundException("Assessment", id.toString()));
    }

    private RecAgencyCandidate findCandidate(UUID tenant, UUID id) {
        return candidateRepo.findByTenantAndId(tenant, id).orElseThrow(() -> new ResourceNotFoundException("Candidate", id.toString()));
    }

    private AssessmentResponse toResponse(RecAgencyAssessment a, Map<UUID, String> roles) {
        String role = null;
        if (a.getRequisitionId() != null) {
            role = roles.computeIfAbsent(a.getRequisitionId(),
                    rid -> requisitionRepo.findByTenantAndId(a.getTenantId(), rid).map(RecAgencyRequisition::getTitle).orElse("Role"));
        }
        return new AssessmentResponse(a.getId(), a.getCandidateId(), a.getRequisitionId(), role, a.getKind(), a.getTitle(), a.getProvider(),
                a.getAssessedOn(), a.getStatus(), a.getResult(), a.getScore(), a.getMaxScore(),
                RecAgencyAssessmentRules.percent(a.getScore(), a.getMaxScore()), a.getNotes(), a.getFileEvidenceId() != null, a.getFileName(),
                a.getRecordedByName(), a.getCreatedAt());
    }
}
