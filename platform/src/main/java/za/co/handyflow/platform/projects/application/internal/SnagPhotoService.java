package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.projects.domain.model.SnagItem;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.SnagItemRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Photo files on a snag, kept in the shared evidence store (the same one change order attachments use). A snag's photo links and its
 * photo files together stay within {@link SnagRules#MAX_PHOTOS}. Like all site records, snags take photos until the project is closed.
 */
@Service
@RequiredArgsConstructor
public class SnagPhotoService {

    static final String SOURCE = "projects";
    static final String ENTITY = "SnagItem";

    private final SnagItemRepository snags;
    private final ProjectRepository projects;
    private final EvidenceFacade evidence;

    @Transactional
    public EvidenceResponse upload(TenantId tenant, UUID snagId, MultipartFile file, UUID by, String byName) {
        SnagItem snag = own(tenant, snagId);
        ProjectEditRules.requireSiteRecordsOpen(projects.findByTenantAndId(tenant.getValue(), snag.getProjectId())
                .orElseThrow(() -> notFound("Project")).getStatus());
        if (file == null) throw new HandyFlowException("A photo is required", HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
        int existing = (snag.getPhotoUrls() == null ? 0 : snag.getPhotoUrls().size()) + evidence.listFor(tenant, SOURCE, ENTITY, snagId).size();
        String why = SnagRules.fileProblem(file.getContentType(), file.getOriginalFilename(), file.getSize(), existing);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "SNAG_PHOTO_INVALID");
        return evidence.attach(tenant, file, "SNAG_PHOTO", SOURCE, ENTITY, snagId, null, by, byName);
    }

    @Transactional(readOnly = true)
    public List<EvidenceResponse> list(TenantId tenant, UUID snagId) {
        own(tenant, snagId);
        return evidence.listFor(tenant, SOURCE, ENTITY, snagId);
    }

    /** One photo, only if it belongs to THIS snag. */
    @Transactional(readOnly = true)
    public EvidenceFacade.DownloadedEvidence download(TenantId tenant, UUID snagId, UUID evidenceId) {
        own(tenant, snagId);
        boolean attached = evidence.listFor(tenant, SOURCE, ENTITY, snagId).stream().anyMatch(e -> e.id().equals(evidenceId));
        if (!attached) throw notFound("Photo");
        return evidence.downloadScoped(tenant, SOURCE, ENTITY, evidenceId);
    }

    private SnagItem own(TenantId tenant, UUID snagId) {
        return snags.findByTenantAndId(tenant.getValue(), snagId).orElseThrow(() -> notFound("Snag item"));
    }

    private static HandyFlowException notFound(String what) { return new HandyFlowException(what + " not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
