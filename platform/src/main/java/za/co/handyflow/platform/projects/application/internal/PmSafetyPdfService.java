package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.document.PmLetterhead;
import za.co.handyflow.platform.projects.application.internal.document.PmSafetyDocument;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

/** The health and safety register as a PDF. Same data as the Safety tab, tenant and project checked by the two services. */
@Service
@RequiredArgsConstructor
public class PmSafetyPdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final ProjectRepository projectRepo;
    private final ProjectSafetyService safety;
    private final ProjectPermitService permits;
    private final PmLetterhead letterhead;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(UUID projectId) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());
        TenantId tenant = TenantId.of(tenantId);
        Project project = projectRepo.findByTenantAndId(tenantId, projectId)
                .orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        var lh = letterhead.forTenant(tenant);
        String html = PmSafetyDocument.register(lh.brand(), lh.company(), PmPdfService.info(project),
                safety.overview(tenant, projectId), permits.overview(tenant, projectId), ZonedDateTime.now(SAST));
        return renderer.pdf(PmPdfService.TEMPLATE, Map.of("html", html));
    }
}
