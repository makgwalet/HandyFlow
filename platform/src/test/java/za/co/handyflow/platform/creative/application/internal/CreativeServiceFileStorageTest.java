package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.creative.domain.model.CreDeliverable;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreProof;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.AddDeliverableRequest;
import za.co.handyflow.platform.creative.dto.UploadProofRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Proof and deliverable files go to the file store, are checked first, and are served with a content type the sender cannot choose. */
@ExtendWith(MockitoExtension.class)
class CreativeServiceFileStorageTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreProofApproverRepository approverRepo;
    @Mock private CreProofCommentRepository commentRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @Mock private ApprovalFacade approvalFacade;
    @Mock private FileStorageService fileStorage;
    @Mock private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;
    @Mock private za.co.handyflow.platform.invoicing.application.InvoicingFacade invoicing;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

    private CreativeService service() {
        return new CreativeService(jobRepo, proofRepo, approverRepo, commentRepo, deliverableRepo, emailService, jdbc, approvalFacade, fileStorage, auditTrail, invoicing);
    }

    private UUID myJob() {
        CreJob job = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(job.getId(), MINE)).thenReturn(Optional.of(job));
        return job.getId();
    }

    private static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }

    @Test
    @DisplayName("an uploaded proof is stored in the file store and the row keeps only the key, a checksum and the size")
    void uploadProof_storesFile() throws IOException {
        UUID jobId = myJob();
        when(fileStorage.store(any(), eq("logo.png"), eq("image/png"), any())).thenReturn("key-1");

        // the sender claims text/html; that is ignored
        service().uploadProof(MINE, jobId, new UploadProofRequest("v1", b64(PNG), "logo.png", "text/html", null, null), UUID.randomUUID());

        ArgumentCaptor<String> prefix = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
        verify(fileStorage).store(prefix.capture(), eq("logo.png"), eq("image/png"), bytes.capture());
        assertThat(prefix.getValue()).isEqualTo("creative/" + MINE.getValue() + "/" + jobId + "/proofs");
        assertThat(bytes.getValue()).isEqualTo(PNG);

        ArgumentCaptor<CreProof> saved = ArgumentCaptor.forClass(CreProof.class);
        verify(proofRepo).save(saved.capture());
        CreProof p = saved.getValue();
        assertThat(p.getStorageKey()).isEqualTo("key-1");
        assertThat(p.getFileUrl()).isNull();
        assertThat(p.getFileType()).isEqualTo("image/png");
        assertThat(p.getFileSize()).isEqualTo((long) PNG.length);
        assertThat(p.getChecksum()).hasSize(64);
    }

    @Test
    @DisplayName("a program renamed to .png is refused with a 400 and nothing is stored or saved")
    void uploadProof_rejectsDisguisedProgram() {
        UUID jobId = myJob();
        byte[] exe = {'M', 'Z', 0, 0, 0, 0};

        assertThatThrownBy(() -> service().uploadProof(MINE, jobId, new UploadProofRequest("v1", b64(exe), "logo.png", "image/png", null, null), UUID.randomUUID()))
                .isInstanceOf(HandyFlowException.class)
                .hasMessageContaining("program");
        verifyNothingStored();
    }

    @Test
    @DisplayName("an svg upload is refused")
    void uploadProof_rejectsSvg() {
        UUID jobId = myJob();
        byte[] svg = "<svg><script>alert(1)</script></svg>".getBytes();

        assertThatThrownBy(() -> service().uploadProof(MINE, jobId, new UploadProofRequest("v1", b64(svg), "logo.svg", "image/svg+xml", null, null), UUID.randomUUID()))
                .isInstanceOf(HandyFlowException.class);
        verifyNothingStored();
    }

    @Test
    @DisplayName("a bad preview image refuses the upload and removes the file that was already stored")
    void uploadProof_badThumbnail_discardsFile() throws IOException {
        UUID jobId = myJob();
        when(fileStorage.store(any(), eq("logo.png"), eq("image/png"), any())).thenReturn("key-1");

        assertThatThrownBy(() -> service().uploadProof(MINE, jobId, new UploadProofRequest("v1", b64(PNG), "logo.png", null, b64("not an image".getBytes()), null), UUID.randomUUID()))
                .isInstanceOf(HandyFlowException.class);
        verify(fileStorage).delete("key-1");
        verify(proofRepo, never()).save(any());
    }

    @Test
    @DisplayName("if the proof row cannot be saved, the stored file is removed")
    void uploadProof_saveFails_discardsFile() throws IOException {
        UUID jobId = myJob();
        when(fileStorage.store(any(), any(), any(), any())).thenReturn("key-1");
        when(proofRepo.save(any())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service().uploadProof(MINE, jobId, new UploadProofRequest("v1", b64(PNG), "logo.png", null, null, null), UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
        verify(fileStorage).delete("key-1");
    }

    @Test
    @DisplayName("a proof file is read from the file store and served with the type its name earns, not the stored claim")
    void getProofFile_fromStore() throws IOException {
        UUID jobId = myJob();
        CreProof p = CreProof.createStored(jobId, MINE.getValue(), 1, "v1", "logo.png", "text/html", "key-1", null, "abc", 4, null, UUID.randomUUID());
        when(proofRepo.findById(p.getId())).thenReturn(Optional.of(p));
        when(fileStorage.retrieve("key-1")).thenReturn(PNG);

        var file = service().getProofFile(MINE, jobId, p.getId());

        assertThat(file.content()).isEqualTo(PNG);
        assertThat(file.contentType()).isEqualTo("image/png");
    }

    @Test
    @DisplayName("an older proof with an svg name is served as a download-only type")
    void getProofFile_legacySvg_isOctetStream() {
        UUID jobId = myJob();
        CreProof p = CreProof.create(jobId, MINE.getValue(), 1, "v1", b64("<svg/>".getBytes()), "old.svg", "image/svg+xml", null, null, UUID.randomUUID());
        when(proofRepo.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(service().getProofFile(MINE, jobId, p.getId()).contentType()).isEqualTo("application/octet-stream");
    }

    @Test
    @DisplayName("a deliverable is stored in the file store and counted as delivered work")
    void addDeliverable_storesFile() throws IOException {
        UUID jobId = myJob();
        when(fileStorage.store(any(), eq("final.png"), eq("image/png"), any())).thenReturn("key-2");

        service().addDeliverable(MINE, jobId, new AddDeliverableRequest(b64(PNG), "final.png", "application/zip", 999L, null), UUID.randomUUID());

        ArgumentCaptor<CreDeliverable> saved = ArgumentCaptor.forClass(CreDeliverable.class);
        verify(deliverableRepo).save(saved.capture());
        assertThat(saved.getValue().getStorageKey()).isEqualTo("key-2");
        assertThat(saved.getValue().getFileUrl()).isNull();
        assertThat(saved.getValue().getFileType()).isEqualTo("image/png");
        assertThat(saved.getValue().getFileSize()).isEqualTo((long) PNG.length); // the real size, not the one the sender claimed
    }

    @Test
    @DisplayName("downloading another job's deliverable through your own job id is refused")
    void getDeliverableFile_otherJobs_isNotFound() {
        UUID jobId = myJob();
        CreDeliverable stranger = CreDeliverable.createStored(UUID.randomUUID(), UUID.randomUUID(), "key-9", "abc", "secret.png", "image/png", 4, null, UUID.randomUUID());
        when(deliverableRepo.findById(stranger.getId())).thenReturn(Optional.of(stranger));

        assertThatThrownBy(() -> service().getDeliverableFile(MINE, jobId, stranger.getId())).isInstanceOf(ResourceNotFoundException.class);
        verifyNothingStored();
    }

    @Test
    @DisplayName("a deliverable of the caller's own job is read from the file store")
    void getDeliverableFile_own() throws IOException {
        UUID jobId = myJob();
        CreDeliverable d = CreDeliverable.createStored(jobId, MINE.getValue(), "key-2", "abc", "final.png", "image/png", 4, null, UUID.randomUUID());
        when(deliverableRepo.findById(d.getId())).thenReturn(Optional.of(d));
        when(fileStorage.retrieve("key-2")).thenReturn(PNG);

        var file = service().getDeliverableFile(MINE, jobId, d.getId());

        assertThat(file.content()).isEqualTo(PNG);
        assertThat(file.fileName()).isEqualTo("final.png");
    }

    private void verifyNothingStored() {
        try {
            verify(fileStorage, never()).store(any(), any(), any(), any());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        verify(proofRepo, never()).save(any());
        verify(deliverableRepo, never()).save(any());
    }
}
