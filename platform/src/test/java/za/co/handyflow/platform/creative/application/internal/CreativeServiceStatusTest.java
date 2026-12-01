package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.UploadProofRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeServiceStatusTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreProofApproverRepository approverRepo;
    @Mock private CreProofCommentRepository commentRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @Mock private ApprovalFacade approvalFacade;
    @Mock private FileStorageService fileStorage;
    @Mock private AuditTrailFacade auditTrail;
    @Mock private za.co.handyflow.platform.invoicing.application.InvoicingFacade invoicing;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeService service() {
        return new CreativeService(jobRepo, proofRepo, approverRepo, commentRepo, deliverableRepo, emailService, jdbc, approvalFacade, fileStorage, auditTrail, invoicing);
    }

    private CreJob job() {
        CreJob job = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(job.getId(), MINE)).thenReturn(Optional.of(job));
        return job;
    }

    @Test @DisplayName("moving a job to a status it may not reach is refused with a 409 and nothing is saved or recorded")
    void invalidTransition() {
        CreJob j = job();

        assertThatThrownBy(() -> service().updateStatus(MINE, j.getId(), "DELIVER"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(j.getStatus()).isEqualTo("BRIEFING");
        verify(jobRepo, never()).save(any());
        verifyNoInteractions(auditTrail);
    }

    @Test @DisplayName("an allowed move is saved and recorded with the old and new status")
    void allowedTransition() {
        CreJob j = job();

        service().updateStatus(MINE, j.getId(), "start");

        assertThat(j.getStatus()).isEqualTo("IN_PROGRESS");
        verify(jobRepo).save(j);
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_JOB_STATUS_CHANGED"), eq("CREATIVE_JOB"), eq(j.getId()),
                eq(Map.of("status", "BRIEFING")), eq(Map.of("status", "IN_PROGRESS")));
    }

    @Test @DisplayName("an unknown action is a 400")
    void unknownAction() {
        CreJob j = job();
        assertThatThrownBy(() -> service().updateStatus(MINE, j.getId(), "EXPLODE"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test @DisplayName("a proof cannot be uploaded to a cancelled job, and nothing is stored")
    void proofOnCancelledJob() throws Exception {
        CreJob j = job();
        j.cancel();
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

        assertThatThrownBy(() -> service().uploadProof(MINE, j.getId(),
                new UploadProofRequest("v1", Base64.getEncoder().encodeToString(png), "a.png", null, null, null), UUID.randomUUID()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(fileStorage, never()).store(any(), any(), any(), any());
    }

    @Test @DisplayName("a deleted job cannot be reached by its id")
    void deletedJobIsGone() {
        CreJob j = job();
        org.springframework.test.util.ReflectionTestUtils.setField(j, "deletedAt", java.time.Instant.now());
        assertThatThrownBy(() -> service().updateStatus(MINE, j.getId(), "START"))
                .isInstanceOf(za.co.handyflow.platform.shared.ResourceNotFoundException.class);
    }

    @Test @DisplayName("a job cannot be created for a customer the company does not have")
    void unknownCustomer() {
        UUID stranger = UUID.randomUUID();
        var crm = org.mockito.Mockito.mock(za.co.handyflow.platform.crm.CrmFacade.class);
        when(crm.customerExists(MINE, stranger)).thenReturn(false);
        CreativeService s = service();
        org.springframework.test.util.ReflectionTestUtils.setField(s, "crm", crm);
        var req = new za.co.handyflow.platform.creative.dto.CreateJobRequest(stranger, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> s.createJob(MINE, UUID.randomUUID(), req))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(jobRepo, never()).save(any());
    }

    @Test @DisplayName("deleting a job is recorded")
    void deleteIsAudited() {
        CreJob j = job();
        service().deleteJob(MINE, j.getId());
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_JOB_DELETED"), eq("CREATIVE_JOB"), eq(j.getId()), eq(null), eq(null));
    }

    @Test @DisplayName("asking for a revision records a numbered round with the reason")
    void revisionRoundRecorded() {
        CreJob j = job();
        j.startWork();
        j.sendForApproval();

        service().updateStatus(MINE, j.getId(), "REVISE", " Make the logo bigger ");

        assertThat(j.getStatus()).isEqualTo("IN_REVISION");
        org.mockito.ArgumentCaptor<Object[]> args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("INSERT INTO cre_revisions"), args.capture());
        assertThat(args.getValue()).contains("Make the logo bigger", j.getId());
    }

    @Test @DisplayName("a refused revision records no round")
    void refusedRevisionRecordsNothing() {
        CreJob j = job();

        assertThatThrownBy(() -> service().updateStatus(MINE, j.getId(), "REVISE", null)).isInstanceOf(HandyFlowException.class);
        verifyNoInteractions(jdbc);
    }
}
