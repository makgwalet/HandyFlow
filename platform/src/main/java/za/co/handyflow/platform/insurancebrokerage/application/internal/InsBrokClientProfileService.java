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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A client's stage, segments and contact log. The company defines its own stage and segment names; nothing is pre-filled. The contact log
 * is staff-typed notes only: no message bodies are stored or fetched from any mailbox. A note is only ever added; only its follow-up can be
 * marked done. The change history records the channel, never the note's text.
 */
@Service
@RequiredArgsConstructor
public class InsBrokClientProfileService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    // ---- the company's own stage and segment names ----

    @Transactional(readOnly = true)
    public List<Map<String, Object>> labels(TenantId tenantId) {
        return jdbc.queryForList("SELECT id, kind, name FROM insbrok_client_labels WHERE tenant_id = ? AND active ORDER BY kind, created_at LIMIT 500", tenantId.getValue());
    }

    @Transactional
    public UUID addLabel(TenantId tenantId, String kind, String name, UUID userId) {
        InsBrokRules.requireLabel(kind, name);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_client_labels (id, tenant_id, kind, name, created_by) VALUES (?, ?, ?, ?, ?)", id, tenantId.getValue(), kind, name.trim(), userId);
        history.record(tenantId, "CLIENT_LABEL_SETUP", id, "LABEL_ADDED", kind + " added");
        return id;
    }

    /** Stops a name being offered. Clients that already carry it keep it. */
    @Transactional
    public void retireLabel(TenantId tenantId, UUID id) {
        int n = jdbc.update("UPDATE insbrok_client_labels SET active = FALSE WHERE tenant_id = ? AND id = ? AND active", tenantId.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("InsBrokClientLabel", id.toString());
        history.record(tenantId, "CLIENT_LABEL_SETUP", id, "LABEL_RETIRED", "Label retired");
    }

    // ---- one client ----

    /** The client's stage and segments, and how many follow-ups are still open. */
    @Transactional(readOnly = true)
    public Map<String, Object> profile(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        List<Map<String, Object>> stage = jdbc.queryForList("SELECT l.id, l.name FROM insbrok_clients c JOIN insbrok_client_labels l ON l.id = c.stage_label_id AND l.tenant_id = c.tenant_id "
                + "WHERE c.tenant_id = ? AND c.id = ?", tenantId.getValue(), clientId);
        List<Map<String, Object>> segments = jdbc.queryForList("SELECT l.id, l.name FROM insbrok_client_segments s JOIN insbrok_client_labels l ON l.id = s.label_id AND l.tenant_id = s.tenant_id "
                + "WHERE s.tenant_id = ? AND s.client_id = ? ORDER BY l.name", tenantId.getValue(), clientId);
        Integer open = jdbc.queryForObject("SELECT count(*) FROM insbrok_client_comms WHERE tenant_id = ? AND client_id = ? AND follow_up_on IS NOT NULL AND NOT follow_up_done",
                Integer.class, tenantId.getValue(), clientId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stage", stage.isEmpty() ? null : stage.get(0));
        out.put("segments", segments);
        out.put("openFollowUps", open == null ? 0 : open);
        return out;
    }

    /** Sets or clears the client's stage. */
    @Transactional
    public void setStage(TenantId tenantId, UUID clientId, UUID labelId) {
        access.requireClient(tenantId, clientId);
        String name = labelId == null ? null : requireActiveLabel(tenantId, labelId, "STAGE");
        jdbc.update("UPDATE insbrok_clients SET stage_label_id = ? WHERE tenant_id = ? AND id = ?", labelId, tenantId.getValue(), clientId);
        history.record(tenantId, "CLIENT", clientId, "STAGE_SET", name == null ? "Stage cleared" : "Stage set to " + name);
    }

    @Transactional
    public void addSegment(TenantId tenantId, UUID clientId, UUID labelId, UUID userId) {
        access.requireClient(tenantId, clientId);
        String name = requireActiveLabel(tenantId, labelId, "SEGMENT");
        int n = jdbc.update("INSERT INTO insbrok_client_segments (client_id, label_id, tenant_id, added_by) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING", clientId, labelId, tenantId.getValue(), userId);
        if (n > 0) history.record(tenantId, "CLIENT", clientId, "SEGMENT_ADDED", "Segment added: " + name);
    }

    @Transactional
    public void removeSegment(TenantId tenantId, UUID clientId, UUID labelId) {
        access.requireClient(tenantId, clientId);
        int n = jdbc.update("DELETE FROM insbrok_client_segments WHERE tenant_id = ? AND client_id = ? AND label_id = ?", tenantId.getValue(), clientId, labelId);
        if (n > 0) history.record(tenantId, "CLIENT", clientId, "SEGMENT_REMOVED", "Segment removed");
    }

    // ---- the contact log ----

    @Transactional(readOnly = true)
    public List<Map<String, Object>> comms(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        return jdbc.queryForList("SELECT id, occurred_on AS \"occurredOn\", channel, summary, follow_up_on AS \"followUpOn\", follow_up_done AS \"followUpDone\" "
                + "FROM insbrok_client_comms WHERE tenant_id = ? AND client_id = ? ORDER BY occurred_on DESC, created_at DESC LIMIT 200", tenantId.getValue(), clientId);
    }

    @Transactional
    public UUID addComm(TenantId tenantId, UUID clientId, LocalDate occurredOn, String channel, String summary, LocalDate followUpOn, UUID userId) {
        access.requireClient(tenantId, clientId);
        InsBrokRules.requireComm(occurredOn, channel, summary, followUpOn, LocalDate.now());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_client_comms (id, tenant_id, client_id, occurred_on, channel, summary, follow_up_on, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, Date.valueOf(occurredOn), channel, summary.trim(), followUpOn == null ? null : Date.valueOf(followUpOn), userId);
        history.record(tenantId, "CLIENT", clientId, "CONTACT_NOTED", "Contact noted by " + channel.toLowerCase());
        return id;
    }

    /** Marks a follow-up as done. The note itself is never edited. */
    @Transactional
    public void followUpDone(TenantId tenantId, UUID commId) {
        List<UUID> client = jdbc.queryForList("SELECT client_id FROM insbrok_client_comms WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), commId);
        if (client.isEmpty()) throw new ResourceNotFoundException("InsBrokClientComm", commId.toString());
        access.requireClient(tenantId, client.get(0));
        jdbc.update("UPDATE insbrok_client_comms SET follow_up_done = TRUE WHERE tenant_id = ? AND id = ? AND follow_up_on IS NOT NULL", tenantId.getValue(), commId);
        history.record(tenantId, "CLIENT", client.get(0), "FOLLOW_UP_DONE", "Follow-up marked done");
    }

    private String requireActiveLabel(TenantId tenantId, UUID labelId, String kind) {
        List<String> names = jdbc.queryForList("SELECT name FROM insbrok_client_labels WHERE tenant_id = ? AND id = ? AND kind = ? AND active", String.class, tenantId.getValue(), labelId, kind);
        if (names.isEmpty()) throw new ResourceNotFoundException("InsBrokClientLabel", labelId.toString());
        return names.get(0);
    }
}
