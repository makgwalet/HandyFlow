package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.model.TenderSubmission;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPackageRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderSubmissionRepository;
import za.co.handyflow.platform.compliancetender.dto.RecordTenderSubmissionRequest;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenderSubmissionServiceTest {

    @Mock private AuditTrailFacade trail;
    @Mock private TenderRepository tenderRepository;
    @Mock private TenderPackageRepository packageRepository;
    @Mock private TenderSubmissionRepository submissionRepository;
    @Mock private EvidenceFacade evidenceFacade;

    private static final TenantId TENANT = TenantId.generate();
    private static final UUID USER = UUID.randomUUID();

    private TenderSubmissionService service() {
        return new TenderSubmissionService(tenderRepository, packageRepository, submissionRepository, evidenceFacade, new TenderAuditLog(trail));
    }

    private Tender tender(UUID tenderId, boolean submitted) {
        Tender t = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        if (submitted) {
            t.transitionTo("IN_PREPARATION", USER);
            t.transitionTo("INTERNAL_REVIEW", USER);
            t.transitionTo("READY_TO_SUBMIT", USER);
            t.transitionTo("SUBMITTED", USER);
        }
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(t));
        return t;
    }

    private static RecordTenderSubmissionRequest request() {
        return new RecordTenderSubmissionRequest("PORTAL", "etenders.gov.za", Instant.now().minusSeconds(60), null);
    }

    @Test
    @DisplayName("a submission cannot be recorded before the tender is marked Submitted")
    void record_beforeSubmitted_refused() {
        UUID tenderId = UUID.randomUUID();
        tender(tenderId, false);

        assertThatThrownBy(() -> service().record(TENANT, tenderId, request(), USER, "Sam")).isInstanceOf(HandyFlowException.class).hasMessageContaining("Submitted");
        verifyNoInteractions(submissionRepository);
    }

    @Test
    @DisplayName("a record points at the newest package by id and hash, and an earlier record still waiting for proof is superseded")
    void record_linksNewestPackage_andSupersedesEarlierAttempt() {
        UUID tenderId = UUID.randomUUID();
        tender(tenderId, true);
        TenderPackage pkg = TenderPackage.create(UUID.randomUUID(), TENANT, tenderId, 3, true, false, null, "{}", "[]", "a".repeat(64), "p.pdf",
                "b".repeat(64), "application/pdf", 8, 1, "key", USER, "Sam");
        TenderSubmission earlier = TenderSubmission.record(TENANT, tenderId, null, null, null, "EMAIL", "bids@city.gov.za", Instant.now().minusSeconds(7200), null, USER, "Sam");
        when(packageRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(pkg));
        when(submissionRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(earlier));
        when(submissionRepository.save(any(TenderSubmission.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service().record(TENANT, tenderId, request(), USER, "Sam");

        assertThat(response.status()).isEqualTo("SUBMITTED");
        assertThat(response.packageVersionNo()).isEqualTo(3);
        assertThat(response.packageHash()).isEqualTo("a".repeat(64));
        assertThat(earlier.getStatus()).isEqualTo("SUPERSEDED");
    }

    @Test
    @DisplayName("once a receipt is confirmed no second submission can be recorded")
    void record_afterConfirmed_refused() {
        UUID tenderId = UUID.randomUUID();
        tender(tenderId, true);
        TenderSubmission confirmed = TenderSubmission.record(TENANT, tenderId, null, null, null, "PORTAL", "etenders.gov.za", Instant.now().minusSeconds(7200), null, USER, "Sam");
        confirmed.confirmReceipt(UUID.randomUUID(), "REF-1", USER);
        when(submissionRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(confirmed));

        assertThatThrownBy(() -> service().record(TENANT, tenderId, request(), USER, "Sam")).isInstanceOf(HandyFlowException.class).hasMessageContaining("duplicate");
        verify(submissionRepository, never()).save(any());
    }

    @Test
    @DisplayName("confirming a receipt stores the file as evidence, keeps its id and moves the record to RECEIPT_CONFIRMED")
    void confirmReceipt_attachesEvidence() {
        UUID tenderId = UUID.randomUUID();
        TenderSubmission s = TenderSubmission.record(TENANT, tenderId, null, null, null, "PORTAL", "etenders.gov.za", Instant.now().minusSeconds(60), null, USER, "Sam");
        UUID evidenceId = UUID.randomUUID();
        EvidenceResponse evidence = mock(EvidenceResponse.class);
        when(evidence.id()).thenReturn(evidenceId);
        when(submissionRepository.findByIdForTenant(TENANT, s.getId())).thenReturn(Optional.of(s));
        when(submissionRepository.save(any(TenderSubmission.class))).thenAnswer(inv -> inv.getArgument(0));
        var file = new MockMultipartFile("file", "receipt.pdf", "application/pdf", "%PDF-1.7 receipt".getBytes());
        when(evidenceFacade.attach(TENANT, file, "Tender submission receipt", "compliancetender", "TenderSubmission", s.getId(), null, USER, "Sam")).thenReturn(evidence);

        var response = service().confirmReceipt(TENANT, s.getId(), file, " ACK-77 ", USER, "Sam");

        assertThat(response.status()).isEqualTo("RECEIPT_CONFIRMED");
        assertThat(response.hasReceipt()).isTrue();
        assertThat(response.confirmationNumber()).isEqualTo("ACK-77");
        assertThat(s.getReceiptEvidenceId()).isEqualTo(evidenceId);
    }

    @Test
    @DisplayName("a receipt that is not a PDF or image is refused before anything is stored")
    void confirmReceipt_wrongType_refused() {
        UUID tenderId = UUID.randomUUID();
        TenderSubmission s = TenderSubmission.record(TENANT, tenderId, null, null, null, "PORTAL", "etenders.gov.za", Instant.now().minusSeconds(60), null, USER, "Sam");
        when(submissionRepository.findByIdForTenant(TENANT, s.getId())).thenReturn(Optional.of(s));
        var file = new MockMultipartFile("file", "receipt.exe", "application/octet-stream", new byte[]{1});

        assertThatThrownBy(() -> service().confirmReceipt(TENANT, s.getId(), file, null, USER, "Sam")).isInstanceOf(HandyFlowException.class);
        verifyNoInteractions(evidenceFacade);
        assertThat(s.getStatus()).isEqualTo("SUBMITTED");
    }

    @Test
    @DisplayName("a receipt named .pdf whose contents are something else is refused before anything is stored")
    void confirmReceipt_renamedFile_refused() {
        UUID tenderId = UUID.randomUUID();
        TenderSubmission s = TenderSubmission.record(TENANT, tenderId, null, null, null, "PORTAL", "etenders.gov.za", Instant.now().minusSeconds(60), null, USER, "Sam");
        when(submissionRepository.findByIdForTenant(TENANT, s.getId())).thenReturn(Optional.of(s));
        var file = new MockMultipartFile("file", "receipt.pdf", "application/pdf", new byte[]{'M', 'Z', (byte) 0x90, 0x00, 0x03});

        assertThatThrownBy(() -> service().confirmReceipt(TENANT, s.getId(), file, null, USER, "Sam"))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("program");
        verifyNoInteractions(evidenceFacade);
    }

    @Test
    @DisplayName("a failed submission needs a reason and cannot then be confirmed")
    void markFailed_thenCannotConfirm() {
        UUID tenderId = UUID.randomUUID();
        TenderSubmission s = TenderSubmission.record(TENANT, tenderId, null, null, null, "PORTAL", "etenders.gov.za", Instant.now().minusSeconds(60), null, USER, "Sam");
        when(submissionRepository.findByIdForTenant(TENANT, s.getId())).thenReturn(Optional.of(s));
        when(submissionRepository.save(any(TenderSubmission.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service().markFailed(TENANT, s.getId(), "no")).isInstanceOf(HandyFlowException.class);
        var response = service().markFailed(TENANT, s.getId(), "Portal rejected the file");
        assertThat(response.status()).isEqualTo("FAILED");
        assertThat(response.failureReason()).isEqualTo("Portal rejected the file");

        var file = new MockMultipartFile("file", "receipt.pdf", "application/pdf", new byte[]{1});
        assertThatThrownBy(() -> service().confirmReceipt(TENANT, s.getId(), file, null, USER, "Sam")).isInstanceOf(HandyFlowException.class);
    }
}
