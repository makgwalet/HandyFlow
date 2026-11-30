package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.documents.application.DocumentStore;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Files attached to a quote or an invoice, kept in the shared document store. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private final JdbcTemplate jdbc;
    private final DocumentStore documentStore;

    public record Attachment(UUID id, String fileName, String contentType, long sizeBytes, UUID uploadedBy, Instant uploadedAt) {}

    public record Download(String fileName, String contentType, byte[] content) {}

    @Transactional(readOnly = true)
    public List<Attachment> list(TenantId tenantId, String documentType, UUID documentId) {
        return jdbc.query("SELECT id, file_name, content_type, size_bytes, uploaded_by, uploaded_at FROM inv_attachment "
                        + "WHERE tenant_id = ? AND document_type = ? AND document_id = ? AND deleted_at IS NULL ORDER BY uploaded_at",
                (rs, i) -> new Attachment(rs.getObject("id", UUID.class), rs.getString("file_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
                        rs.getObject("uploaded_by", UUID.class), rs.getTimestamp("uploaded_at").toInstant()),
                tenantId.getValue(), documentType, documentId);
    }

    @Transactional
    public Attachment add(TenantId tenantId, String documentType, UUID documentId, String fileName, String contentType, byte[] content, UUID userId) {
        requireDocument(tenantId, documentType, documentId);
        int count = list(tenantId, documentType, documentId).size();
        String problem = AttachmentRules.problem(fileName, content == null ? 0 : content.length, count);
        if (problem != null) throw new IllegalArgumentException(problem);
        String name = AttachmentRules.cleanName(fileName);
        String key;
        try {
            key = documentStore.put(tenantId, "INVOICING", "invoicing/" + documentType.toLowerCase() + "/" + documentId, name, contentType, content);
        } catch (IOException e) {
            throw new IllegalStateException("The file could not be saved. Try again.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inv_attachment (id, tenant_id, document_type, document_id, file_name, content_type, size_bytes, storage_key, uploaded_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), documentType, documentId, name, contentType, content.length, key, userId);
        log.info("Attached file to {} {} tenant={} bytes={}", documentType, documentId, tenantId.getValue(), content.length);
        return new Attachment(id, name, contentType, content.length, userId, Instant.now());
    }

    @Transactional(readOnly = true)
    public Download download(TenantId tenantId, String documentType, UUID documentId, UUID attachmentId) {
        var rows = jdbc.queryForList("SELECT file_name, content_type, storage_key FROM inv_attachment WHERE id = ? AND tenant_id = ? AND document_type = ? AND document_id = ? AND deleted_at IS NULL",
                attachmentId, tenantId.getValue(), documentType, documentId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Attachment", attachmentId.toString());
        try {
            byte[] bytes = documentStore.get(tenantId, (String) rows.get(0).get("storage_key"));
            return new Download((String) rows.get(0).get("file_name"), (String) rows.get(0).get("content_type"), bytes);
        } catch (IOException e) {
            throw new IllegalStateException("The file could not be read. Try again.");
        }
    }

    @Transactional
    public void remove(TenantId tenantId, String documentType, UUID documentId, UUID attachmentId) {
        var rows = jdbc.queryForList("SELECT storage_key FROM inv_attachment WHERE id = ? AND tenant_id = ? AND document_type = ? AND document_id = ? AND deleted_at IS NULL",
                attachmentId, tenantId.getValue(), documentType, documentId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Attachment", attachmentId.toString());
        jdbc.update("UPDATE inv_attachment SET deleted_at = now() WHERE id = ? AND tenant_id = ?", attachmentId, tenantId.getValue());
        try {
            documentStore.delete(tenantId, (String) rows.get(0).get("storage_key"), "Removed from the document by a user");
        } catch (IOException e) {
            log.warn("Attachment {} was removed but its file could not be deleted: {}", attachmentId, e.getMessage());
        }
    }

    private void requireDocument(TenantId tenantId, String documentType, UUID documentId) {
        String table = "INVOICE".equals(documentType) ? "invoices" : "quotes";
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, documentId, tenantId.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException("INVOICE".equals(documentType) ? "Invoice" : "Quote", documentId.toString());
    }
}
