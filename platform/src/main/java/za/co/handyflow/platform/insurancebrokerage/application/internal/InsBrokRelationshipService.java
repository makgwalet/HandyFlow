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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The people around a client (directors, trustees, a spouse, authorised contacts) and groups of related clients (a family, a holding
 * company and its subsidiaries). One person can be recorded against several clients; a group links the clients themselves. Everything here
 * follows the same client access as the rest of the module. Nothing here holds an identity number.
 */
@Service
@RequiredArgsConstructor
public class InsBrokRelationshipService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    // ---- people ----

    @Transactional(readOnly = true)
    public List<Map<String, Object>> contacts(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        return jdbc.queryForList("SELECT id, full_name AS \"fullName\", role, email, phone, preferred_channel AS \"preferredChannel\", "
                + "is_primary AS \"primary\", authorised_to_instruct AS \"authorisedToInstruct\", notes, ended_on AS \"endedOn\" "
                + "FROM insbrok_client_contacts WHERE tenant_id = ? AND client_id = ? "
                + "ORDER BY (ended_on IS NOT NULL), is_primary DESC, full_name LIMIT 200", tenantId.getValue(), clientId);
    }

    @Transactional
    public UUID addContact(TenantId tenantId, UUID clientId, String fullName, String role, String email, String phone, String channel,
                           boolean primary, boolean authorised, String notes, UUID userId) {
        access.requireClient(tenantId, clientId);
        requireClientExists(tenantId, clientId);
        InsBrokRules.requireContact(fullName, role, email, phone, channel, notes);
        UUID id = UUID.randomUUID();
        if (primary) jdbc.update("UPDATE insbrok_client_contacts SET is_primary = FALSE WHERE tenant_id = ? AND client_id = ?", tenantId.getValue(), clientId);
        jdbc.update("INSERT INTO insbrok_client_contacts (id, tenant_id, client_id, full_name, role, email, phone, preferred_channel, is_primary, "
                + "authorised_to_instruct, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, tenantId.getValue(), clientId,
                fullName.trim(), role, blankToNull(email), blankToNull(phone), blankToNull(channel), primary, authorised, blankToNull(notes), userId);
        history.record(tenantId, "CLIENT", clientId, "PERSON_ADDED", "Person added (" + role + ")");
        return id;
    }

    @Transactional
    public void updateContact(TenantId tenantId, UUID contactId, String fullName, String role, String email, String phone, String channel,
                              boolean primary, boolean authorised, String notes) {
        UUID clientId = clientOf(tenantId, contactId);
        access.requireClient(tenantId, clientId);
        InsBrokRules.requireContact(fullName, role, email, phone, channel, notes);
        if (primary) jdbc.update("UPDATE insbrok_client_contacts SET is_primary = FALSE WHERE tenant_id = ? AND client_id = ? AND id <> ?",
                tenantId.getValue(), clientId, contactId);
        jdbc.update("UPDATE insbrok_client_contacts SET full_name = ?, role = ?, email = ?, phone = ?, preferred_channel = ?, is_primary = ?, "
                + "authorised_to_instruct = ?, notes = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", fullName.trim(), role, blankToNull(email),
                blankToNull(phone), blankToNull(channel), primary, authorised, blankToNull(notes), tenantId.getValue(), contactId);
        history.record(tenantId, "CLIENT", clientId, "PERSON_CHANGED", "Person changed (" + role + ")");
    }

    /** Ends a person's link to the client from today. They stay on record. */
    @Transactional
    public void endContact(TenantId tenantId, UUID contactId) {
        UUID clientId = clientOf(tenantId, contactId);
        access.requireClient(tenantId, clientId);
        jdbc.update("UPDATE insbrok_client_contacts SET ended_on = ?, is_primary = FALSE, updated_at = now() WHERE tenant_id = ? AND id = ? AND ended_on IS NULL",
                Date.valueOf(LocalDate.now()), tenantId.getValue(), contactId);
        history.record(tenantId, "CLIENT", clientId, "PERSON_ENDED", "Person ended");
    }

    // ---- groups ----

    /** The groups a client belongs to, with their members. A person who sees only some clients sees only those members. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> groupsForClient(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        List<Object> scopeArgs = new ArrayList<>();
        String scope = access.clientScope(tenantId, "c", scopeArgs);
        List<Map<String, Object>> groups = jdbc.queryForList("SELECT g.id, g.name, g.group_type AS \"groupType\" FROM insbrok_client_groups g "
                + "JOIN insbrok_client_group_members m ON m.group_id = g.id AND m.tenant_id = g.tenant_id "
                + "WHERE g.tenant_id = ? AND m.client_id = ? ORDER BY g.name", tenantId.getValue(), clientId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> g : groups) {
            String sql = "SELECT c.id AS \"clientId\", c.client_name AS \"clientName\", m.member_role AS \"memberRole\" "
                    + "FROM insbrok_client_group_members m JOIN insbrok_clients c ON c.id = m.client_id AND c.tenant_id = m.tenant_id "
                    + "WHERE m.tenant_id = ? AND m.group_id = ? "
                    + (scope.isEmpty() ? "" : "AND (c.id = ? OR (TRUE" + scope + ")) ") + "ORDER BY c.client_name";
            List<Object> args = new ArrayList<>(List.of(tenantId.getValue(), g.get("id")));
            if (!scope.isEmpty()) { args.add(clientId); args.addAll(scopeArgs); }
            List<Map<String, Object>> members = jdbc.queryForList(sql, args.toArray());
            Map<String, Object> row = new LinkedHashMap<>(g);
            row.put("members", members);
            out.add(row);
        }
        return out;
    }

    @Transactional
    public UUID createGroup(TenantId tenantId, String name, String type, UUID clientId, String memberRole, UUID userId) {
        InsBrokRules.requireGroup(name, type, memberRole);
        access.requireClient(tenantId, clientId);
        requireClientExists(tenantId, clientId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_client_groups (id, tenant_id, name, group_type, created_by) VALUES (?, ?, ?, ?, ?)",
                id, tenantId.getValue(), name.trim(), type, userId);
        jdbc.update("INSERT INTO insbrok_client_group_members (group_id, tenant_id, client_id, member_role) VALUES (?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, memberRole);
        history.record(tenantId, "CLIENT", clientId, "GROUP_STARTED", "Started a group (" + type + ")");
        return id;
    }

    @Transactional
    public void addMember(TenantId tenantId, UUID groupId, UUID clientId, String memberRole) {
        InsBrokRules.requireGroupRole(memberRole);
        requireGroupExists(tenantId, groupId);
        access.requireClient(tenantId, clientId);
        requireClientExists(tenantId, clientId);
        Integer already = jdbc.queryForObject("SELECT count(*) FROM insbrok_client_group_members WHERE group_id = ? AND client_id = ?", Integer.class, groupId, clientId);
        if (already != null && already > 0) throw new IllegalArgumentException("That client is already in this group");
        jdbc.update("INSERT INTO insbrok_client_group_members (group_id, tenant_id, client_id, member_role) VALUES (?, ?, ?, ?)",
                groupId, tenantId.getValue(), clientId, memberRole);
        history.record(tenantId, "CLIENT", clientId, "GROUP_JOINED", "Added to a group (" + memberRole + ")");
    }

    /** Takes a client out of a group. A group left with no clients is removed. */
    @Transactional
    public void removeMember(TenantId tenantId, UUID groupId, UUID clientId) {
        requireGroupExists(tenantId, groupId);
        access.requireClient(tenantId, clientId);
        int removed = jdbc.update("DELETE FROM insbrok_client_group_members WHERE tenant_id = ? AND group_id = ? AND client_id = ?", tenantId.getValue(), groupId, clientId);
        if (removed == 0) throw new ResourceNotFoundException("InsBrokGroupMember", clientId.toString());
        jdbc.update("DELETE FROM insbrok_client_groups g WHERE g.tenant_id = ? AND g.id = ? AND NOT EXISTS "
                + "(SELECT 1 FROM insbrok_client_group_members m WHERE m.group_id = g.id)", tenantId.getValue(), groupId);
        history.record(tenantId, "CLIENT", clientId, "GROUP_LEFT", "Removed from a group");
    }

    // ---- helpers ----

    private UUID clientOf(TenantId tenantId, UUID contactId) {
        List<UUID> rows = jdbc.queryForList("SELECT client_id FROM insbrok_client_contacts WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), contactId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokClientContact", contactId.toString());
        return rows.get(0);
    }

    private void requireClientExists(TenantId tenantId, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_clients WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), clientId);
        if (n == null || n == 0) throw new ResourceNotFoundException("InsBrokClient", clientId.toString());
    }

    private void requireGroupExists(TenantId tenantId, UUID groupId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_client_groups WHERE tenant_id = ? AND id = ?", Integer.class, tenantId.getValue(), groupId);
        if (n == null || n == 0) throw new ResourceNotFoundException("InsBrokClientGroup", groupId.toString());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
