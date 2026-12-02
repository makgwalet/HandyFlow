package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskAttachmentRules;
import za.co.handyflow.platform.desk.domain.model.DeskComment;
import za.co.handyflow.platform.desk.domain.model.DeskStatusRules;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.DeskCommentRepository;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.AttachmentDto;
import za.co.handyflow.platform.desk.dto.AttachmentFile;
import za.co.handyflow.platform.desk.dto.PortalAttachmentDto;
import za.co.handyflow.platform.documents.application.DocumentScanner;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Files on tickets. Every file passes the same gate: size and count limits, a check of the file's real type from its
 * opening bytes, then the platform malware scanner. INFECTED is always refused; with
 * {@code app.desk.attachments.scan-required=true} a file that could not be scanned is refused too. Customers can only
 * see and fetch files marked shared, and can only add to their own ticket through its private link.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeskAttachmentService {

    private final JdbcTemplate jdbc;
    private final DeskTicketRepository ticketRepo;
    private final DeskCommentRepository commentRepo;
    private final FileStorageService storage;
    private final DocumentScanner scanner;
    private final AuditTrailFacade auditTrail;

    @Value("${app.desk.attachments.scan-required:false}")
    private boolean scanRequired;

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    private DeskTicket ticketOf(TenantId tenantId, UUID ticketId) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        return t;
    }

    /** The ticket that owns a stored file, after checking the signed-in person may see it. */
    private DeskTicket ticketOfFile(TenantId tenantId, UUID ticketId) {
        return ticketOf(tenantId, ticketId);
    }

    private DeskTicket ticketByToken(String token) {
        return ticketRepo.findByPublicToken(token)
                .orElseThrow(() -> new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    // ── Listing ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AttachmentDto> list(TenantId tenantId, UUID ticketId) {
        ticketOf(tenantId, ticketId);
        return jdbc.query("SELECT id, file_name, file_type, file_size, uploaded_by, uploaded_by_type, shared, scan_status, created_at "
                        + "FROM desk_attachments WHERE ticket_id = ? AND tenant_id = ? AND storage_key IS NOT NULL ORDER BY created_at",
                (rs, i) -> new AttachmentDto(rs.getObject("id", UUID.class), rs.getString("file_name"), rs.getString("file_type"),
                        rs.getLong("file_size"), rs.getString("uploaded_by"), rs.getString("uploaded_by_type"), rs.getBoolean("shared"),
                        rs.getString("scan_status"), rs.getTimestamp("created_at").toInstant()),
                ticketId, tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public List<PortalAttachmentDto> listForCustomer(String token) {
        DeskTicket t = ticketByToken(token);
        return jdbc.query("SELECT id, file_name, file_size, uploaded_by_type, created_at FROM desk_attachments "
                        + "WHERE ticket_id = ? AND tenant_id = ? AND shared = TRUE AND storage_key IS NOT NULL ORDER BY created_at",
                (rs, i) -> new PortalAttachmentDto(rs.getObject("id", UUID.class), rs.getString("file_name"), rs.getLong("file_size"),
                        "CUSTOMER".equals(rs.getString("uploaded_by_type")), rs.getTimestamp("created_at").toInstant()),
                t.getId(), t.getTenantId().getValue());
    }

    // ── Upload ────────────────────────────────────────────────────────────────

    @Transactional
    public AttachmentDto uploadAsStaff(TenantId tenantId, UUID ticketId, MultipartFile file, String uploaderName, boolean shared) {
        DeskTicket t = ticketOf(tenantId, ticketId);
        if (!DeskStatusRules.isEditable(t.getStatus())) {
            throw new HandyFlowException("This ticket is closed", HttpStatus.CONFLICT, "DESK_TICKET_CLOSED");
        }
        AttachmentDto saved = store(t, file, uploaderName == null ? "Staff" : uploaderName, false, shared);
        auditTrail.record(tenantId, "DESK_ATTACHMENT_ADDED", "DESK_TICKET", t.getId(), null,
                Map.of("ticketNumber", t.getTicketNumber(), "file", saved.fileName(), "shared", shared));
        return saved;
    }

    @Transactional
    public PortalAttachmentDto uploadAsCustomer(String token, MultipartFile file) {
        DeskTicket t = ticketByToken(token);
        if (!DeskStatusRules.isEditable(t.getStatus())) {
            throw new HandyFlowException("This request is closed", HttpStatus.CONFLICT, "DESK_TICKET_CLOSED");
        }
        String who = t.getRequesterName() == null || t.getRequesterName().isBlank() ? "Customer" : t.getRequesterName();
        AttachmentDto a = store(t, file, who, true, true);
        return new PortalAttachmentDto(a.id(), a.fileName(), a.size(), true, a.createdAt());
    }

    /** The one gate every file passes before anything is stored. */
    private AttachmentDto store(DeskTicket t, MultipartFile file, String uploaderName, boolean customer, boolean shared) {
        if (file == null || file.isEmpty()) throw bad("A file is required", "FILE_REQUIRED");
        long max = customer ? DeskAttachmentRules.MAX_CUSTOMER_BYTES : DeskAttachmentRules.MAX_STAFF_BYTES;
        if (file.getSize() > max) {
            throw new HandyFlowException("The file is too large (maximum " + (max / (1024 * 1024)) + " MB).",
                    HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE");
        }
        String name = DeskAttachmentRules.safeName(file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            log.error("Could not read uploaded ticket file '{}': {}", name, e.getMessage());
            throw new HandyFlowException("The file could not be read", HttpStatus.INTERNAL_SERVER_ERROR, "READ_FAILED");
        }
        String problem = DeskAttachmentRules.problem(name, bytes, customer);
        if (problem != null) throw bad(problem, "FILE_TYPE_NOT_ALLOWED");

        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM desk_attachments WHERE ticket_id = ? AND tenant_id = ? AND storage_key IS NOT NULL",
                Integer.class, t.getId(), t.getTenantId().getValue());
        Integer mine = jdbc.queryForObject("SELECT COUNT(*) FROM desk_attachments WHERE ticket_id = ? AND tenant_id = ? AND uploaded_by_type = 'CUSTOMER' AND storage_key IS NOT NULL",
                Integer.class, t.getId(), t.getTenantId().getValue());
        String limit = DeskAttachmentRules.limitProblem(total == null ? 0 : total, mine == null ? 0 : mine, customer);
        if (limit != null) throw new HandyFlowException(limit, HttpStatus.CONFLICT, "DESK_ATTACHMENT_LIMIT");

        String contentType = DeskAttachmentRules.contentTypeFor(name, bytes);
        DocumentScanner.Result scan = scanner.scan(name, contentType, bytes);
        if (scan.status() == DocumentScanner.Status.INFECTED) {
            log.warn("Ticket file '{}' rejected by the malware scan: {}", name, scan.detail());
            throw new HandyFlowException("The file was rejected by the malware scan and was not stored",
                    HttpStatus.UNPROCESSABLE_ENTITY, "FILE_INFECTED");
        }
        if (scanRequired && scan.status() != DocumentScanner.Status.CLEAN) {
            throw new HandyFlowException("The file could not be scanned, so it was not stored. Try again shortly.",
                    HttpStatus.SERVICE_UNAVAILABLE, "SCAN_UNAVAILABLE");
        }
        String scanStatus = scan.status() == DocumentScanner.Status.CLEAN ? "CLEAN" : "SKIPPED";

        String key;
        try {
            key = storage.store("desk/" + t.getTenantId().getValue() + "/" + t.getId(), name, contentType, bytes);
        } catch (IOException e) {
            log.error("Could not store ticket file '{}': {}", name, e.getMessage());
            throw new HandyFlowException("The file could not be stored", HttpStatus.INTERNAL_SERVER_ERROR, "STORE_FAILED");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO desk_attachments (id, ticket_id, tenant_id, file_name, file_type, file_size, uploaded_by, "
                            + "storage_key, sha256, scan_status, uploaded_by_type, shared) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    id, t.getId(), t.getTenantId().getValue(), name, contentType, (long) bytes.length, uploaderName,
                    key, sha256(bytes), scanStatus, customer ? "CUSTOMER" : "STAFF", shared);
        } catch (RuntimeException e) {
            try { storage.delete(key); } catch (IOException ignored) { /* nothing more to do */ }
            throw e;
        }
        commentRepo.save(DeskComment.create(t.getId(), t.getTenantId().getValue(),
                customer ? uploaderName : "System", customer ? "CUSTOMER" : "SYSTEM", !shared,
                (customer ? "Attached a file: " : "File attached: ") + name));
        return new AttachmentDto(id, name, contentType, bytes.length, uploaderName, customer ? "CUSTOMER" : "STAFF", shared,
                scanStatus, java.time.Instant.now());
    }

    private static String sha256(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ── Download, share, delete ───────────────────────────────────────────────

    private record Row(UUID ticketId, String name, String type, String key, boolean shared) {}

    private Row row(UUID tenant, UUID id) {
        List<Row> r = jdbc.query("SELECT ticket_id, file_name, file_type, storage_key, shared FROM desk_attachments "
                        + "WHERE id = ? AND tenant_id = ? AND storage_key IS NOT NULL",
                (rs, i) -> new Row(rs.getObject("ticket_id", UUID.class), rs.getString("file_name"), rs.getString("file_type"),
                        rs.getString("storage_key"), rs.getBoolean("shared")), id, tenant);
        if (r == null || r.isEmpty()) throw new HandyFlowException("File not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return r.get(0);
    }

    private AttachmentFile read(Row r) {
        try {
            return new AttachmentFile(r.name(), r.type() == null ? "application/octet-stream" : r.type(), storage.retrieve(r.key()));
        } catch (IOException e) {
            log.error("Could not read stored ticket file '{}': {}", r.name(), e.getMessage());
            throw new HandyFlowException("The file could not be read", HttpStatus.INTERNAL_SERVER_ERROR, "READ_FAILED");
        }
    }

    /** Not read-only: a download from a confidential ticket is written to its access log. */
    @Transactional
    public AttachmentFile download(TenantId tenantId, UUID attachmentId) {
        Row r = row(tenantId.getValue(), attachmentId);
        DeskTicket t = ticketOfFile(tenantId, r.ticketId());
        DeskAccess.logConfidential(jdbc, tenantId, t, "DOWNLOAD");
        return read(r);
    }

    /**
     * For the platform-admin inbox only (via DeskPlatformService, which has already confirmed the ticket is INTERNAL and not
     * confidential). It skips the tenant user checks but insists the file belongs to that ticket, so an id from another
     * ticket or company looks like a file that does not exist.
     */
    @Transactional(readOnly = true)
    AttachmentFile downloadForPlatform(UUID tenantId, UUID ticketId, UUID attachmentId) {
        Row r = row(tenantId, attachmentId);
        if (!r.ticketId().equals(ticketId)) {
            throw new HandyFlowException("File not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        return read(r);
    }

    @Transactional(readOnly = true)
    public AttachmentFile downloadForCustomer(String token, UUID attachmentId) {
        DeskTicket t = ticketByToken(token);
        Row r = row(t.getTenantId().getValue(), attachmentId);
        // A file on another ticket, or one staff have not shared, looks exactly like a file that does not exist.
        if (!r.ticketId().equals(t.getId()) || !r.shared()) {
            throw new HandyFlowException("File not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        return read(r);
    }

    @Transactional
    public void setShared(TenantId tenantId, UUID attachmentId, boolean shared) {
        Row r = row(tenantId.getValue(), attachmentId);
        ticketOfFile(tenantId, r.ticketId());
        jdbc.update("UPDATE desk_attachments SET shared = ? WHERE id = ? AND tenant_id = ?", shared, attachmentId, tenantId.getValue());
        auditTrail.record(tenantId, "DESK_ATTACHMENT_SHARING_CHANGED", "DESK_TICKET", r.ticketId(), Map.of("shared", r.shared()),
                Map.of("file", r.name(), "shared", shared));
    }

    @Transactional
    public void delete(TenantId tenantId, UUID attachmentId) {
        Row r = row(tenantId.getValue(), attachmentId);
        ticketOfFile(tenantId, r.ticketId());
        jdbc.update("DELETE FROM desk_attachments WHERE id = ? AND tenant_id = ?", attachmentId, tenantId.getValue());
        try { storage.delete(r.key()); } catch (IOException e) { log.warn("Could not remove stored ticket file: {}", e.getMessage()); }
        auditTrail.record(tenantId, "DESK_ATTACHMENT_REMOVED", "DESK_TICKET", r.ticketId(), Map.of("file", r.name()), null);
    }
}
