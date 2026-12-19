package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The complaints register: what a client complained about, who is handling it and how it ended. It sets no response-time targets and claims no
 * standard is met; it shows how many days a complaint has been open. Details can be edited only while the complaint is just received; after
 * that it only moves on (received, investigating, resolved, closed) and a closed complaint is final. Adviser access applies through the
 * client. The history keeps the new status, never the subject, details or note.
 */
@Service
@RequiredArgsConstructor
public class InsBrokComplaintService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT k.id, k.client_id AS \"clientId\", c.client_name AS \"clientName\", k.received_on AS \"receivedOn\", k.subject, k.details, k.status, "
                + "k.handler_user_id AS \"handlerUserId\", k.outcome_note AS \"outcomeNote\", k.resolved_on AS \"resolvedOn\", k.closed_on AS \"closedOn\" "
                + "FROM insbrok_complaints k JOIN insbrok_clients c ON c.id = k.client_id AND c.tenant_id = k.tenant_id WHERE k.tenant_id = ? ";
        if (status != null && !status.isBlank()) { sql += "AND k.status = ? "; args.add(status); }
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        List<Map<String, Object>> rows = jdbc.queryForList(sql + "ORDER BY k.received_on DESC, k.created_at DESC LIMIT 500", args.toArray());
        LocalDate today = LocalDate.now();
        for (Map<String, Object> r : rows) {
            LocalDate received = ((Date) r.get("receivedOn")).toLocalDate();
            LocalDate closed = r.get("closedOn") == null ? null : ((Date) r.get("closedOn")).toLocalDate();
            r.put("daysOpen", InsBrokRules.complaintDaysOpen(received, closed, today));
        }
        return rows;
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID clientId, LocalDate receivedOn, String subject, String details, UUID userId) {
        InsBrokRules.requireComplaint(receivedOn, subject, details, LocalDate.now());
        access.requireClient(tenantId, clientId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_complaints (id, tenant_id, client_id, received_on, subject, details, handler_user_id, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, Date.valueOf(receivedOn), subject.trim(), blankToNull(details), userId, userId);
        history.record(tenantId, "CLIENT", clientId, "COMPLAINT_RECEIVED", "Complaint received");
        return id;
    }

    /** Edits a complaint that has only been received. */
    @Transactional
    public void update(TenantId tenantId, UUID id, LocalDate receivedOn, String subject, String details) {
        Map<String, Object> k = require(tenantId, id);
        if (!"RECEIVED".equals(String.valueOf(k.get("status")))) throw new IllegalStateException("Only a complaint that has not been taken up can be edited");
        InsBrokRules.requireComplaint(receivedOn, subject, details, LocalDate.now());
        jdbc.update("UPDATE insbrok_complaints SET received_on = ?, subject = ?, details = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'RECEIVED'",
                Date.valueOf(receivedOn), subject.trim(), blankToNull(details), tenantId.getValue(), id);
        history.record(tenantId, "CLIENT", (UUID) k.get("client_id"), "COMPLAINT_EDITED", "Complaint edited");
    }

    /** Sets or removes the person handling a complaint that is not yet closed. The handler must be a user of this company. */
    @Transactional
    public void setHandler(TenantId tenantId, UUID id, UUID handlerUserId) {
        Map<String, Object> k = require(tenantId, id);
        if ("CLOSED".equals(String.valueOf(k.get("status")))) throw new IllegalStateException("A closed complaint cannot be reassigned");
        if (handlerUserId != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, handlerUserId, tenantId.getValue());
            if (n == null || n == 0) throw new IllegalArgumentException("Choose a person from your company");
        }
        jdbc.update("UPDATE insbrok_complaints SET handler_user_id = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", handlerUserId, tenantId.getValue(), id);
        history.record(tenantId, "CLIENT", (UUID) k.get("client_id"), "COMPLAINT_HANDLER", handlerUserId == null ? "Complaint handler removed" : "Complaint handler changed");
    }

    /** Moves a complaint on. Resolving needs an outcome note; resolving and closing stamp the date. */
    @Transactional
    public void move(TenantId tenantId, UUID id, String status, String note) {
        Map<String, Object> k = require(tenantId, id);
        String from = String.valueOf(k.get("status"));
        InsBrokRules.requireComplaintMove(from, status, note);
        jdbc.update("UPDATE insbrok_complaints SET status = ?, outcome_note = COALESCE(?, outcome_note), resolved_on = CASE WHEN ? = 'RESOLVED' THEN CURRENT_DATE ELSE resolved_on END, "
                + "closed_on = CASE WHEN ? = 'CLOSED' THEN CURRENT_DATE ELSE closed_on END, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, blankToNull(note), status, status, tenantId.getValue(), id, from);
        history.record(tenantId, "CLIENT", (UUID) k.get("client_id"), "COMPLAINT_" + status, "Complaint " + status.toLowerCase());
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status FROM insbrok_complaints WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokComplaint", id.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        return rows.get(0);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
