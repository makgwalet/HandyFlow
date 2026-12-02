package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse;
import za.co.handyflow.platform.approvals.dto.ApprovalStepResponse;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreJobPortal;
import za.co.handyflow.platform.creative.domain.model.CreProof;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreativePortalServiceTest {

    @Mock private CreJobPortalRepository portalRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreProofCommentRepository commentRepo;
    @Mock private CreMilestoneRepository milestoneRepo;
    @Mock private CreTaskRepository taskRepo;
    @Mock private CreRevisionRepository revisionRepo;
    @Mock private CreDeliveryPackageRepository packageRepo;
    @Mock private CreDeliveryItemRepository itemRepo;
    @Mock private CreativeService creativeService;
    @Mock private ApprovalFacade approvalFacade;
    @Mock private InvoicingFacade invoicing;
    @Mock private AuditTrailFacade auditTrail;
    @Mock private JdbcTemplate jdbc;

    private CreativePortalService service;
    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID user = UUID.randomUUID();
    private CreJob job;

    @BeforeEach
    void setUp() {
        service = new CreativePortalService(portalRepo, jobRepo, proofRepo, commentRepo, milestoneRepo, taskRepo, revisionRepo, packageRepo, itemRepo,
                creativeService, approvalFacade, invoicing, auditTrail, jdbc);
        job = CreJob.create(tenant, null, "Acme", null, "Poster", "DESIGN", null, null, "NORMAL", null, null, null, null, null, user);
        lenient().when(jobRepo.findByIdAndTenantId(job.getId(), tenant)).thenReturn(Optional.of(job));
        lenient().when(portalRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        lenient().when(milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenReturn(List.of());
        lenient().when(taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(any())).thenReturn(List.of());
        lenient().when(revisionRepo.findByJobIdOrderByRoundNumberAsc(any())).thenReturn(List.of());
        lenient().when(proofRepo.findByJobIdOrderByVersionNumberDesc(any())).thenReturn(List.of());
        lenient().when(packageRepo.findByJobIdOrderByCreatedAtDesc(any())).thenReturn(List.of());
    }

    private CreJobPortal portal(boolean actions, Instant expires) {
        CreJobPortal p = CreJobPortal.create(tenant, job.getId(), "a".repeat(64), expires, actions, false, user);
        when(portalRepo.findByToken(p.getToken())).thenReturn(Optional.of(p));
        return p;
    }

    @Test @DisplayName("A new link has a 64-character token and withdraws the one before it")
    void createWithdrawsOld() {
        CreJobPortal old = CreJobPortal.create(tenant, job.getId(), "b".repeat(64), Instant.now().plus(Duration.ofDays(5)), false, false, user);
        when(portalRepo.findByJobIdAndRevokedAtIsNull(job.getId())).thenReturn(Optional.of(old));

        PortalResponse r = service.create(tenant, job.getId(), new PortalSettingsRequest(7, true, false), user);

        assertThat(old.getRevokedAt()).isNotNull();
        ArgumentCaptor<CreJobPortal> saved = ArgumentCaptor.forClass(CreJobPortal.class);
        verify(portalRepo).save(saved.capture());
        assertThat(saved.getValue().getToken()).hasSize(64).isNotEqualTo(old.getToken());
        assertThat(saved.getValue().isAllowActions()).isTrue();
        assertThat(saved.getValue().isShowComments()).isFalse();
        assertThat(r.url()).endsWith(saved.getValue().getToken());
        verify(auditTrail).record(eq(tenant), eq("CREATIVE_PORTAL_REGENERATED"), any(), eq(job.getId()), any(), any());
    }

    @Test @DisplayName("Actions are off unless asked for, and the length must be 1 to 365 days")
    void createDefaultsAndLimits() {
        PortalResponse r = service.create(tenant, job.getId(), null, user);
        assertThat(r.allowActions()).isFalse();
        assertThat(r.showComments()).isFalse();
        assertThatThrownBy(() -> service.create(tenant, job.getId(), new PortalSettingsRequest(0, null, null), user))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.create(tenant, job.getId(), new PortalSettingsRequest(366, null, null), user))
                .isInstanceOf(HandyFlowException.class);
    }

    @Test @DisplayName("An unknown or wrongly sized token is a plain 404")
    void unknownToken() {
        assertThatThrownBy(() -> service.view("short")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.view(null)).isInstanceOf(ResourceNotFoundException.class);
        when(portalRepo.findByToken("c".repeat(64))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.view("c".repeat(64))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("A withdrawn or expired link answers 410")
    void spentLinks() {
        CreJobPortal revoked = portal(false, Instant.now().plus(Duration.ofDays(5)));
        revoked.revoke();
        assertThatThrownBy(() -> service.view(revoked.getToken())).isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.GONE);

        reset(portalRepo);
        lenient().when(portalRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        CreJobPortal expired = portal(false, Instant.now().minus(Duration.ofDays(1)));
        assertThatThrownBy(() -> service.view(expired.getToken())).isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.GONE);
    }

    @Test @DisplayName("Viewing counts the view and shows the job without internal detail")
    void view() {
        CreJobPortal p = portal(false, Instant.now().plus(Duration.ofDays(5)));
        PublicPortalResponse r = service.view(p.getToken());
        assertThat(p.getViewCount()).isEqualTo(1);
        assertThat(r.title()).isEqualTo("Poster");
        assertThat(r.reference()).startsWith("JOB-");
        assertThat(r.actionsEnabled()).isFalse();
        assertThat(r.comments()).isEmpty();
        assertThat(r.quote()).isNull();
        assertThat(r.invoice()).isNull();
    }

    @Test @DisplayName("Approving is refused when the link does not allow actions, and nothing is approved")
    void actionsOff() {
        CreJobPortal p = portal(false, Instant.now().plus(Duration.ofDays(5)));
        assertThatThrownBy(() -> service.approve(p.getToken(), UUID.randomUUID(), new PortalActionRequest("Pat", null, null), "1.2.3.4"))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        verify(creativeService, never()).approveProofByToken(any(), any(), any());
    }

    @Test @DisplayName("A proof of another job cannot be reached through this link")
    void otherJobsProof() {
        CreJobPortal p = portal(true, Instant.now().plus(Duration.ofDays(5)));
        CreProof foreign = CreProof.create(UUID.randomUUID(), tenant.getValue(), 1, "v1", null, "a.png", "image/png", null, null, user);
        when(proofRepo.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.approve(p.getToken(), foreign.getId(), new PortalActionRequest("Pat", null, null), "1.2.3.4"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.proofFile(p.getToken(), foreign.getId())).isInstanceOf(ResourceNotFoundException.class);
        verify(creativeService, never()).approveProofByToken(any(), any(), any());
    }

    @Test @DisplayName("A single-approver proof is approved through the approval engine's own step link")
    void approves() {
        CreJobPortal p = portal(true, Instant.now().plus(Duration.ofDays(5)));
        CreProof proof = CreProof.create(job.getId(), tenant.getValue(), 1, "v1", null, "a.png", "image/png", null, null, user);
        when(proofRepo.findById(proof.getId())).thenReturn(Optional.of(proof));
        ApprovalStepResponse step = mock(ApprovalStepResponse.class);
        when(step.status()).thenReturn("PENDING");
        when(step.publicToken()).thenReturn("step-token");
        ApprovalRequestResponse request = mock(ApprovalRequestResponse.class);
        when(request.status()).thenReturn("IN_PROGRESS");
        when(request.steps()).thenReturn(List.of(step));
        when(approvalFacade.getLatestRequestForEntity(tenant, "creative", "PROOF", proof.getId())).thenReturn(Optional.of(request));

        service.approve(p.getToken(), proof.getId(), new PortalActionRequest(" Pat ", "pat@x.co", null), "1.2.3.4");

        ArgumentCaptor<ApproveProofRequest> req = ArgumentCaptor.forClass(ApproveProofRequest.class);
        verify(creativeService).approveProofByToken(eq("step-token"), req.capture(), eq("1.2.3.4"));
        assertThat(req.getValue().clientName()).isEqualTo("Pat");
    }

    @Test @DisplayName("A proof with several approvers cannot be decided from the portal")
    void multiApprover() {
        CreJobPortal p = portal(true, Instant.now().plus(Duration.ofDays(5)));
        CreProof proof = CreProof.create(job.getId(), tenant.getValue(), 1, "v1", null, "a.png", "image/png", null, null, user);
        when(proofRepo.findById(proof.getId())).thenReturn(Optional.of(proof));
        ApprovalStepResponse a = mock(ApprovalStepResponse.class), b = mock(ApprovalStepResponse.class);
        ApprovalRequestResponse request = mock(ApprovalRequestResponse.class);
        when(request.steps()).thenReturn(List.of(a, b));
        when(approvalFacade.getLatestRequestForEntity(tenant, "creative", "PROOF", proof.getId())).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.requestChanges(p.getToken(), proof.getId(), new PortalActionRequest(null, null, "Make the logo bigger")))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
        verify(creativeService, never()).rejectProofByToken(any(), any());
    }

    @Test @DisplayName("Asking for changes needs a reason")
    void needsReason() {
        CreJobPortal p = portal(true, Instant.now().plus(Duration.ofDays(5)));
        assertThatThrownBy(() -> service.requestChanges(p.getToken(), UUID.randomUUID(), new PortalActionRequest(null, null, "  ")))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
