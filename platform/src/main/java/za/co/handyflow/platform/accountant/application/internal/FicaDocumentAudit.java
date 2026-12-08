package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Append-only trail of who touched a FICA document. Survives deleting the document. */
@Component
@RequiredArgsConstructor
public class FicaDocumentAudit {
    private final JdbcTemplate jdbc;

    public void record(UUID tenantId, UUID clientId, UUID docId, String action, String fileName, String docType, UUID actorId, boolean portal) {
        jdbc.update("INSERT INTO acc_fica_document_events (tenant_id, client_id, doc_id, action, file_name, doc_type, actor_id, actor_type) VALUES (?,?,?,?,?,?,?,?)",
                tenantId, clientId, docId, action, fileName, docType, actorId, portal ? "PORTAL_USER" : "STAFF");
    }
}
