package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientAgreement;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientAgreementRepository;
import za.co.handyflow.platform.recruitmentagency.dto.CvDownload;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The signed copy of a client agreement, kept as evidence against the agreement. Replacing it keeps the earlier file in Evidence. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyAgreementFileService {

    private static final String SOURCE_MODULE = "recruitmentagency";
    private static final String ENTITY_TYPE = "ClientAgreement";

    private final RecAgencyClientAgreementRepository agreementRepo;
    private final EvidenceFacade evidenceFacade;

    @Transactional
    public String uploadSignedCopy(TenantId tenantId, UUID agreementId, MultipartFile file, UUID userId, String userName) {
        if (file == null || file.isEmpty()) {
            throw new HandyFlowException("Choose the signed agreement file to upload", HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
        }
        RecAgencyClientAgreement agreement = find(tenantId, agreementId);
        EvidenceResponse evidence = evidenceFacade.attach(tenantId, file, "SIGNED_AGREEMENT", SOURCE_MODULE, ENTITY_TYPE, agreementId,
                null, userId, userName);
        agreement.attachSignedCopy(evidence.id(), evidence.fileName());
        agreementRepo.save(agreement);
        log.info("Signed agreement copy uploaded agreement={} tenant={}", agreementId, tenantId.getValue());
        return evidence.fileName();
    }

    @Transactional(readOnly = true)
    public CvDownload downloadSignedCopy(TenantId tenantId, UUID agreementId) {
        RecAgencyClientAgreement agreement = find(tenantId, agreementId);
        if (agreement.getSignedEvidenceId() == null) {
            throw new HandyFlowException("No signed copy has been uploaded for this agreement", HttpStatus.NOT_FOUND, "NO_SIGNED_COPY");
        }
        var file = evidenceFacade.downloadScoped(tenantId, SOURCE_MODULE, ENTITY_TYPE, agreement.getSignedEvidenceId());
        return new CvDownload(file.content(), file.fileName(), file.contentType());
    }

    private RecAgencyClientAgreement find(TenantId tenantId, UUID id) {
        return agreementRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Agreement", id.toString()));
    }
}
