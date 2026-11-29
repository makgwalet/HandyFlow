package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.accounting.domain.model.AccJournalAttachment;
import za.co.handyflow.platform.accounting.domain.model.AccJournalEntry;
import za.co.handyflow.platform.accounting.domain.repository.AccJournalAttachmentRepository;
import za.co.handyflow.platform.accounting.domain.repository.AccJournalEntryRepository;
import za.co.handyflow.platform.accounting.domain.rules.JournalAttachmentRules;
import za.co.handyflow.platform.accounting.dto.JournalAttachmentResponse;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** Supporting documents against a journal entry: attach, list, download, remove (draft journals only). */
@Slf4j
@Service
@RequiredArgsConstructor
public class JournalAttachmentService {

    public record Download(String fileName, String contentType, byte[] content) {}

    private final AccJournalEntryRepository journalRepo;
    private final AccJournalAttachmentRepository attachmentRepo;
    private final FileStorageService fileStorage;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public List<JournalAttachmentResponse> list(TenantId tenantId, UUID journalId) {
        journal(tenantId, journalId);
        return attachmentRepo.findLive(tenantId.getValue(), journalId).stream().map(JournalAttachmentService::view).toList();
    }

    @Transactional
    public JournalAttachmentResponse add(TenantId tenantId, UUID journalId, UUID userId, MultipartFile file) {
        journal(tenantId, journalId);
        if (file == null || file.isEmpty()) throw new HandyFlowException("Choose a file to attach.", HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String name = JournalAttachmentRules.cleanName(file.getOriginalFilename());
        String problem = JournalAttachmentRules.addProblem(name, file.getContentType(), file.getSize(),
                attachmentRepo.countLive(tenantId.getValue(), journalId));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String key;
        try {
            key = fileStorage.store("accounting-journals/" + tenantId.getValue() + "/" + journalId, name, file.getContentType(), file.getBytes());
        } catch (IOException e) {
            log.error("Could not store attachment for journal {}: {}", journalId, e.getMessage(), e);
            throw new HandyFlowException("The file could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
        AccJournalAttachment a = attachmentRepo.save(AccJournalAttachment.of(tenantId.getValue(), journalId, name,
                file.getContentType().toLowerCase(), file.getSize(), key, userId));
        if (auditTrail != null) auditTrail.record(tenantId, "JOURNAL_ATTACHMENT_ADDED", "JOURNAL_ENTRY", journalId, null, java.util.Map.of("fileName", name));
        return view(a);
    }

    @Transactional(readOnly = true)
    public Download download(TenantId tenantId, UUID journalId, UUID attachmentId) {
        journal(tenantId, journalId);
        AccJournalAttachment a = attachmentRepo.findLiveById(tenantId.getValue(), journalId, attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("JournalAttachment", attachmentId.toString()));
        try {
            return new Download(a.getFileName(), a.getContentType(), fileStorage.retrieve(a.getStorageKey()));
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
    }

    @Transactional
    public void remove(TenantId tenantId, UUID journalId, UUID attachmentId) {
        AccJournalEntry entry = journal(tenantId, journalId);
        String problem = JournalAttachmentRules.removeProblem(entry.getStatus());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "ATTACHMENT_LOCKED");
        AccJournalAttachment a = attachmentRepo.findLiveById(tenantId.getValue(), journalId, attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("JournalAttachment", attachmentId.toString()));
        a.markRemoved();
        attachmentRepo.save(a);
        if (auditTrail != null) auditTrail.record(tenantId, "JOURNAL_ATTACHMENT_REMOVED", "JOURNAL_ENTRY", journalId, java.util.Map.of("fileName", a.getFileName()), null);
    }

    private AccJournalEntry journal(TenantId tenantId, UUID id) {
        return journalRepo.findActiveById(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
    }

    private static JournalAttachmentResponse view(AccJournalAttachment a) {
        return new JournalAttachmentResponse(a.getId(), a.getFileName(), a.getContentType(), a.getSizeBytes(), a.getUploadedBy(), a.getUploadedAt());
    }
}
