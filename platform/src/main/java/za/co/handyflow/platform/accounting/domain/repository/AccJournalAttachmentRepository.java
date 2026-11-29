package za.co.handyflow.platform.accounting.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.accounting.domain.model.AccJournalAttachment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccJournalAttachmentRepository extends JpaRepository<AccJournalAttachment, UUID> {

    @Query("SELECT a FROM AccJournalAttachment a WHERE a.tenantId = :tenantId AND a.journalId = :journalId AND a.deletedAt IS NULL ORDER BY a.uploadedAt")
    List<AccJournalAttachment> findLive(UUID tenantId, UUID journalId);

    @Query("SELECT a FROM AccJournalAttachment a WHERE a.tenantId = :tenantId AND a.journalId = :journalId AND a.id = :id AND a.deletedAt IS NULL")
    Optional<AccJournalAttachment> findLiveById(UUID tenantId, UUID journalId, UUID id);

    @Query("SELECT COUNT(a) FROM AccJournalAttachment a WHERE a.tenantId = :tenantId AND a.journalId = :journalId AND a.deletedAt IS NULL")
    long countLive(UUID tenantId, UUID journalId);
}
