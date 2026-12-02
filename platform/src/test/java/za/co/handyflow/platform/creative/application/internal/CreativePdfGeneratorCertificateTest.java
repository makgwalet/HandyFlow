package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreProof;
import za.co.handyflow.platform.creative.domain.repository.CreDeliverableRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreProofRepository;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativePdfGeneratorCertificateTest {

    @Mock private CreJobRepository jobRepo;
    @Mock private CreProofRepository proofRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private JdbcTemplate jdbc;
    @Mock private FileStorageService fileStorage;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private static final byte[] FILE = {9, 8, 7};

    private CreativePdfGenerator generator() {
        return new CreativePdfGenerator(jobRepo, proofRepo, deliverableRepo, jdbc, fileStorage, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private CreProof approvedProof(UUID jobId, UUID tenant, String checksum) {
        CreProof p = CreProof.createStored(jobId, tenant, 2, "Logo v2", "logo.png", "image/png", "key-1", null, checksum, FILE.length, null, null);
        p.approve("Sam Client", "sam@client.test", "203.0.113.5");
        when(proofRepo.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test @DisplayName("an approved proof gives a PDF and the issue is audited with the file check result")
    void certificate() throws Exception {
        CreJob j = job();
        CreProof p = approvedProof(j.getId(), MINE.getValue(), CreCertificateRules.sha256(FILE));
        when(fileStorage.retrieve("key-1")).thenReturn(FILE);

        byte[] pdf = generator().generateApprovalCertificate(MINE, j.getId(), p.getId());

        assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
        ArgumentCaptor<Map<String, ?>> after = ArgumentCaptor.forClass(Map.class);
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_CERTIFICATE_ISSUED"), eq("CREATIVE_PROOF"), eq(p.getId()), any(), after.capture());
        assertThat(after.getValue().get("integrity")).isEqualTo("VERIFIED");
    }

    @Test @DisplayName("a changed stored file is reported as a mismatch, and an unreadable one as unreadable, but the certificate is still issued")
    void integrityOutcomes() throws Exception {
        CreJob j = job();
        CreProof p = approvedProof(j.getId(), MINE.getValue(), CreCertificateRules.sha256(new byte[]{1}));
        when(fileStorage.retrieve("key-1")).thenReturn(FILE);
        generator().generateApprovalCertificate(MINE, j.getId(), p.getId());
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_CERTIFICATE_ISSUED"), any(), any(), any(), eq(Map.of("jobId", j.getId().toString(), "integrity", "MISMATCH")));

        when(fileStorage.retrieve("key-1")).thenThrow(new IOException("gone"));
        generator().generateApprovalCertificate(MINE, j.getId(), p.getId());
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_CERTIFICATE_ISSUED"), any(), any(), any(), eq(Map.of("jobId", j.getId().toString(), "integrity", "UNREADABLE")));
    }

    @Test @DisplayName("a proof that is not approved has no certificate")
    void notApproved() {
        CreJob j = job();
        CreProof p = CreProof.createStored(j.getId(), MINE.getValue(), 1, "t", "a.png", "image/png", "k", null, "x", 1, null, null);
        when(proofRepo.findById(p.getId())).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> generator().generateApprovalCertificate(MINE, j.getId(), p.getId()))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrorCode()).isEqualTo("PROOF_NOT_APPROVED");
                });
        verify(auditTrail, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test @DisplayName("a proof of another job or another company is not found, even with a valid job of mine")
    void ownership() {
        CreJob j = job();
        CreProof otherJob = approvedProof(UUID.randomUUID(), MINE.getValue(), "x");
        CreProof otherTenant = approvedProof(j.getId(), UUID.randomUUID(), "x");

        assertThatThrownBy(() -> generator().generateApprovalCertificate(MINE, j.getId(), otherJob.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> generator().generateApprovalCertificate(MINE, j.getId(), otherTenant.getId())).isInstanceOf(ResourceNotFoundException.class);
        verify(auditTrail, never()).record(any(), any(), any(), any(), any(), any());
    }
}
