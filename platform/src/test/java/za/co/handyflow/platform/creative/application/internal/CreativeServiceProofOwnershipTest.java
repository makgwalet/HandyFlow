package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreProof;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.AddCommentRequest;
import za.co.handyflow.platform.creative.dto.ConfigureApprovalRequest;
import za.co.handyflow.platform.creative.dto.SendProofRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * A proof must belong to the job named in the path, and that job to the caller's tenant. Before this check a proof was looked up by its id alone, so a person in
 * one tenant could read, comment on, configure or send another tenant's proof by pairing their own job id with that proof's id.
 */
@ExtendWith(MockitoExtension.class)
class CreativeServiceProofOwnershipTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreProofApproverRepository approverRepo;
    @Mock private CreProofCommentRepository commentRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @Mock private ApprovalFacade approvalFacade;
    @Mock private za.co.handyflow.platform.shared.FileStorageService fileStorage;
    @Mock private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;
    @Mock private za.co.handyflow.platform.invoicing.application.InvoicingFacade invoicing;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeService service() {
        return new CreativeService(jobRepo, proofRepo, approverRepo, commentRepo, deliverableRepo, emailService, jdbc, approvalFacade, fileStorage, auditTrail, invoicing);
    }

    private UUID myJob() {
        CreJob job = CreJob.create(MINE, null, "Client", "client@example.com", "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(job.getId(), MINE)).thenReturn(Optional.of(job));
        return job.getId();
    }

    /** A proof that belongs to some other job, which is in some other tenant. */
    private CreProof strangersProof() {
        CreProof p = CreProof.create(UUID.randomUUID(), UUID.randomUUID(), 1, "Secret", "c2VjcmV0", "secret.png", "image/png", null, null, UUID.randomUUID());
        when(proofRepo.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    @DisplayName("downloading a proof file through someone else's proof id is refused and nothing is returned")
    void getProofFile_otherJobsProof_isNotFound() {
        UUID jobId = myJob();
        CreProof stranger = strangersProof();

        assertThatThrownBy(() -> service().getProofFile(MINE, jobId, stranger.getId())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("a team comment on someone else's proof is refused and nothing is saved")
    void addTeamComment_otherJobsProof_isNotFound() {
        UUID jobId = myJob();
        CreProof stranger = strangersProof();

        assertThatThrownBy(() -> service().addTeamComment(MINE, jobId, stranger.getId(), new AddCommentRequest("hello", null, null, null, null), "Me"))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(commentRepo);
    }

    @Test
    @DisplayName("sending someone else's proof for approval is refused and nothing is emailed or submitted")
    void sendProof_otherJobsProof_isNotFound() {
        UUID jobId = myJob();
        CreProof stranger = strangersProof();

        assertThatThrownBy(() -> service().sendProofToClient(MINE, jobId, stranger.getId(), new SendProofRequest("a@example.com", null)))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(approvalFacade);
        verifyNoInteractions(emailService);
    }

    @Test
    @DisplayName("configuring approvers on someone else's proof is refused and nothing is saved")
    void configureApprovers_otherJobsProof_isNotFound() {
        UUID jobId = myJob();
        CreProof stranger = strangersProof();

        assertThatThrownBy(() -> service().configureApprovers(MINE, jobId, stranger.getId(), new ConfigureApprovalRequest("SEQUENTIAL", List.of(new za.co.handyflow.platform.creative.dto.AddApproverRequest("A", "a@example.com")))))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(approverRepo, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("a proof of the caller's own job is still found")
    void getProofFile_ownProof_isReturned() {
        UUID jobId = myJob();
        CreProof own = CreProof.create(jobId, MINE.getValue(), 1, "Logo v1", java.util.Base64.getEncoder().encodeToString("bytes".getBytes()), "logo.png", "image/png", null, null, UUID.randomUUID());
        when(proofRepo.findById(own.getId())).thenReturn(Optional.of(own));

        var file = service().getProofFile(MINE, jobId, own.getId());

        assertThat(file.fileName()).isEqualTo("logo.png");
        assertThat(file.contentType()).isEqualTo("image/png");
    }
}
