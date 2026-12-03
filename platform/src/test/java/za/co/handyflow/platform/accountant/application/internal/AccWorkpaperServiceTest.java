package za.co.handyflow.platform.accountant.application.internal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.accountant.domain.model.AccWorkpaperAudit;
import za.co.handyflow.platform.accountant.domain.model.AccWorkpaperFile;
import za.co.handyflow.platform.accountant.domain.repository.AccClientRepository;
import za.co.handyflow.platform.accountant.domain.repository.AccWorkpaperAuditRepository;
import za.co.handyflow.platform.accountant.domain.repository.AccWorkpaperFileRepository;
import za.co.handyflow.platform.accountant.domain.repository.AccWorkpaperFolderRepository;
import za.co.handyflow.platform.accountant.dto.UpdateWorkpaperStatusRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import org.mockito.ArgumentCaptor;

/** Workpaper status changes go through the review controls and leave a note in the audit log. */
class AccWorkpaperServiceTest {
    AccClientRepository clientRepo = mock(AccClientRepository.class);
    AccWorkpaperFolderRepository folderRepo = mock(AccWorkpaperFolderRepository.class);
    AccWorkpaperFileRepository fileRepo = mock(AccWorkpaperFileRepository.class);
    AccWorkpaperAuditRepository auditRepo = mock(AccWorkpaperAuditRepository.class);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    AccWorkpaperService service;

    UUID tenant = UUID.randomUUID(), client = UUID.randomUUID(), folder = UUID.randomUUID();
    UUID preparer = UUID.randomUUID(), other = UUID.randomUUID();
    TenantId tenantId = TenantId.of(tenant);
    AccWorkpaperFile file;

    @BeforeEach void setUp() {
        service = new AccWorkpaperService(clientRepo, folderRepo, fileRepo, auditRepo, jdbc);
        file = AccWorkpaperFile.create(tenant, client, folder, "tb.xlsx", "application/pdf", 10L, "AAAA", 1);
        when(fileRepo.findByTenantIdAndId(tenant, file.getId())).thenReturn(Optional.of(file));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(1L);
    }

    UpdateWorkpaperStatusRequest req(String status, String reason) {
        return new UpdateWorkpaperStatusRequest(status, null, reason);
    }

    void prepared() {
        service.updateFileStatus(tenantId, client, file.getId(), req("PREPARED", null), preparer, true, false);
    }

    void expect(HttpStatus status, String code, Runnable r) {
        HandyFlowException e = assertThrows(HandyFlowException.class, r::run);
        assertEquals(status, e.getStatus());
        assertEquals(code, e.getErrorCode());
    }

    @Test void preparerCannotReviewTheirOwnFileWhenSomeoneElseCan() {
        prepared();
        expect(HttpStatus.FORBIDDEN, "SEGREGATION_OF_DUTIES",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), preparer, true, false));
        assertEquals("PREPARED", file.getReviewStatus());
    }

    @Test void someoneElseCanReviewAndASignerCanSignOffAndTheAuditSaysSo() {
        prepared();
        service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), other, true, false);
        service.updateFileStatus(tenantId, client, file.getId(), req("SIGNED_OFF", null), other, true, true);
        assertEquals("SIGNED_OFF", file.getReviewStatus());
        ArgumentCaptor<AccWorkpaperAudit> c = ArgumentCaptor.forClass(AccWorkpaperAudit.class);
        verify(auditRepo, times(3)).save(c.capture());
        assertEquals("REVIEWED -> SIGNED_OFF", c.getAllValues().get(2).getNote());
    }

    @Test void signOffWithoutThePermissionIsRefused() {
        prepared();
        service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), other, true, false);
        expect(HttpStatus.FORBIDDEN, "SIGNOFF_PERMISSION_REQUIRED",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("SIGNED_OFF", null), other, true, false));
    }

    @Test void onePersonPracticeNeedsAReasonThenItIsRecorded() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(0L);
        prepared();
        expect(HttpStatus.BAD_REQUEST, "REASON_REQUIRED",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), preparer, true, false));
        service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", "Sole practitioner, no one to review"), preparer, true, false);
        assertEquals("REVIEWED", file.getReviewStatus());
        ArgumentCaptor<AccWorkpaperAudit> c = ArgumentCaptor.forClass(AccWorkpaperAudit.class);
        verify(auditRepo, atLeastOnce()).save(c.capture());
        assertTrue(c.getValue().getNote().contains("same person"));
        assertTrue(c.getValue().getNote().contains("Sole practitioner"));
    }

    @Test void signedOffFileIsLockedAgainstDeleteUntilReopened() {
        prepared();
        service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), other, true, false);
        service.updateFileStatus(tenantId, client, file.getId(), req("SIGNED_OFF", null), other, true, true);
        expect(HttpStatus.CONFLICT, "FILE_LOCKED", () -> service.deleteFile(tenantId, client, file.getId(), other));
        expect(HttpStatus.BAD_REQUEST, "REASON_REQUIRED",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("DRAFT", null), other, true, true));
        service.updateFileStatus(tenantId, client, file.getId(), req("DRAFT", "Client supplied a late invoice"), other, true, true);
        assertEquals("DRAFT", file.getReviewStatus());
        service.deleteFile(tenantId, client, file.getId(), other);
        assertNotNull(file.getDeletedAt());
    }

    @Test void reviewWithoutTheReviewPermissionIsRefused() {
        prepared();
        expect(HttpStatus.FORBIDDEN, "REVIEW_PERMISSION_REQUIRED",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("REVIEWED", null), other, false, false));
        assertEquals("PREPARED", file.getReviewStatus());
    }

    @Test void unknownStatusIsABadRequest() {
        expect(HttpStatus.BAD_REQUEST, "INVALID_STATUS",
                () -> service.updateFileStatus(tenantId, client, file.getId(), req("APPROVED", null), preparer, true, true));
    }
}
