package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.EntityScopeRules.Pick;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Links universe items and engagements to the shared legal entities and business units (V1157). Records scope; it does not yet limit who can see what. */
@Service
@RequiredArgsConstructor
public class AuditEntityScopeService {

    public record Line(UUID legalEntityId, String legalName, UUID businessUnitId, String businessUnitName) {}
    public record UniverseScope(UUID universeEntryId, String mode, List<Line> lines) {}
    public record EngagementScope(UUID engagementId, List<Line> lines, String summary) {}
    public record Tag(String kind, UUID id, String name, UUID legalEntityId, String legalName, UUID businessUnitId, String businessUnitName) {}
    public record Overview(int universeItems, int unassigned, int assigned, int groupWide, int engagementsWithoutScope, int engagements, String note) {}

    static final String NOTE = "Linking records the scope. It does not by itself limit who can see an engagement. Items that were there before are left unassigned until someone assigns them.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    // ---- universe ------------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public UniverseScope universe(TenantId tenant, UUID id) {
        String mode = modeOf(tenant.getValue(), id);
        return new UniverseScope(id, mode, lines("audit_universe_entity_links", "universe_entry_id", tenant.getValue(), id, false));
    }

    @Transactional
    public UniverseScope setUniverse(TenantId tenant, UUID id, String mode, List<Pick> picks, UUID by) {
        UUID t = tenant.getValue();
        String before = modeOf(t, id);
        List<Pick> list = EntityScopeRules.distinct(picks);
        String mp = EntityScopeRules.modeProblem(mode, list.size());
        if (mp != null) throw bad(mp);
        check(list, t);
        jdbc.update("DELETE FROM audit_universe_entity_links WHERE tenant_id = ? AND universe_entry_id = ?", t, id);
        for (Pick p : list)
            jdbc.update("INSERT INTO audit_universe_entity_links (tenant_id, universe_entry_id, legal_entity_id, business_unit_id, created_by) VALUES (?,?,?,?,?)", t, id, p.legalEntityId(), p.businessUnitId(), by);
        jdbc.update("UPDATE audit_universe_entries SET entity_scope = ? WHERE tenant_id = ? AND id = ?", mode, t, id);
        trail.record(tenant, "AUDIT_UNIVERSE_ENTITY_SCOPE_CHANGED", "AUDIT_UNIVERSE_ENTRY", id, Map.of("mode", before), Map.of("mode", mode, "links", list.size()));
        return universe(tenant, id);
    }

    // ---- engagements ---------------------------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public EngagementScope engagement(TenantId tenant, UUID id) {
        engagementStatus(tenant.getValue(), id);
        List<Line> l = lines("audit_engagement_scope", "engagement_id", tenant.getValue(), id, true);
        return new EngagementScope(id, l, EntityScopeRules.scopeLine((int) l.stream().map(Line::legalEntityId).distinct().count(), (int) l.stream().filter(x -> x.businessUnitId() != null).count()));
    }

    /** Replaces the scope. Lines that stay are left alone; lines that go are marked removed with who and when, so the history shows. */
    @Transactional
    public EngagementScope setEngagement(TenantId tenant, UUID id, List<Pick> picks, UUID by) {
        UUID t = tenant.getValue();
        String problem = EntityScopeRules.engagementProblem(engagementStatus(t, id));
        if (problem != null) throw bad(problem);
        List<Pick> list = EntityScopeRules.distinct(picks);
        check(list, t);
        List<Pick> tagged = taggedPicks(t, id);
        int stranded = EntityScopeRules.stranded(tagged, list);
        if (stranded > 0) throw bad(stranded + (stranded == 1 ? " workpaper or finding is" : " workpapers and findings are") + " tagged with an entity or unit this scope would drop. Change their tags first.");
        Set<Pick> keep = new HashSet<>(list);
        List<Pick> current = jdbc.query("SELECT legal_entity_id, business_unit_id FROM audit_engagement_scope WHERE tenant_id = ? AND engagement_id = ? AND removed_at IS NULL",
                (rs, i) -> new Pick((UUID) rs.getObject(1), (UUID) rs.getObject(2)), t, id);
        for (Pick c : current) if (!keep.contains(c))
            jdbc.update("UPDATE audit_engagement_scope SET removed_at = now(), removed_by = ? WHERE tenant_id = ? AND engagement_id = ? AND legal_entity_id = ? AND business_unit_id IS NOT DISTINCT FROM ? AND removed_at IS NULL",
                    by, t, id, c.legalEntityId(), c.businessUnitId());
        Set<Pick> have = new HashSet<>(current);
        for (Pick p : list) if (!have.contains(p))
            jdbc.update("INSERT INTO audit_engagement_scope (tenant_id, engagement_id, legal_entity_id, business_unit_id, added_by) VALUES (?,?,?,?,?)", t, id, p.legalEntityId(), p.businessUnitId(), by);
        trail.record(tenant, "AUDIT_ENGAGEMENT_SCOPE_CHANGED", "AUDIT_ENGAGEMENT", id, Map.of("lines", current.size()), Map.of("lines", list.size()));
        return engagement(tenant, id);
    }

    /** Starts an engagement's scope from the entities of the universe item it audits. Refused when the item is unassigned or group-wide, or the engagement already has a scope. */
    @Transactional
    public EngagementScope copyFromUniverse(TenantId tenant, UUID engagementId, UUID by) {
        UUID t = tenant.getValue();
        String problem = EntityScopeRules.engagementProblem(engagementStatus(t, engagementId));
        if (problem != null) throw bad(problem);
        if (!engagement(tenant, engagementId).lines().isEmpty()) throw bad("This engagement already has a scope. Change it directly.");
        List<UUID> u = jdbc.queryForList("SELECT universe_entry_id FROM audit_engagements WHERE tenant_id = ? AND id = ?", UUID.class, t, engagementId);
        if (u.isEmpty() || u.get(0) == null) throw bad("This engagement is not tied to an audit universe item.");
        List<Pick> picks = jdbc.query("SELECT legal_entity_id, business_unit_id FROM audit_universe_entity_links WHERE tenant_id = ? AND universe_entry_id = ?",
                (rs, i) -> new Pick((UUID) rs.getObject(1), (UUID) rs.getObject(2)), t, u.get(0));
        if (picks.isEmpty()) throw bad("The universe item has no legal entity assigned, so there is nothing to copy.");
        return setEngagement(tenant, engagementId, picks, by);
    }

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenant) {
        UUID t = tenant.getValue();
        Map<String, Integer> m = new HashMap<>();
        jdbc.query("SELECT entity_scope, count(*) FROM audit_universe_entries WHERE tenant_id = ? AND active GROUP BY 1", rs -> { m.put(rs.getString(1), rs.getInt(2)); }, t);
        int eng = jdbc.queryForObject("SELECT count(*) FROM audit_engagements WHERE tenant_id = ?", Integer.class, t);
        int without = jdbc.queryForObject("SELECT count(*) FROM audit_engagements e WHERE e.tenant_id = ? AND NOT EXISTS (SELECT 1 FROM audit_engagement_scope s WHERE s.engagement_id = e.id AND s.removed_at IS NULL)", Integer.class, t);
        int a = m.getOrDefault("ASSIGNED", 0), g = m.getOrDefault("GROUP_WIDE", 0), u = m.getOrDefault("UNASSIGNED", 0);
        return new Overview(a + g + u, u, a, g, without, eng, NOTE);
    }

    // ---- tagging workpapers and findings -------------------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<Tag> tags(TenantId tenant, UUID engagementId) {
        engagementStatus(tenant.getValue(), engagementId);
        List<Tag> out = new java.util.ArrayList<>();
        out.addAll(jdbc.query("SELECT 'WORKPAPER', w.id, w.file_name, w.legal_entity_id, e.legal_name, w.business_unit_id, b.name FROM audit_workpaper_files w JOIN legal_entities e ON e.id = w.legal_entity_id LEFT JOIN business_units b ON b.id = w.business_unit_id "
                + "WHERE w.tenant_id = ? AND w.engagement_id = ? AND w.deleted_at IS NULL ORDER BY lower(e.legal_name), lower(w.file_name)", (rs, i) -> tag(rs), tenant.getValue(), engagementId));
        out.addAll(jdbc.query("SELECT 'FINDING', f.id, f.title, f.legal_entity_id, e.legal_name, f.business_unit_id, b.name FROM audit_findings f JOIN legal_entities e ON e.id = f.legal_entity_id LEFT JOIN business_units b ON b.id = f.business_unit_id "
                + "WHERE f.tenant_id = ? AND f.engagement_id = ? ORDER BY lower(e.legal_name), lower(f.title)", (rs, i) -> tag(rs), tenant.getValue(), engagementId));
        return out;
    }

    /** Tags a workpaper file with the entity (and unit) it is about, or clears the tag when {@code tag} is null. The tag must be inside the engagement's scope. */
    @Transactional
    public void tagWorkpaper(TenantId tenant, UUID id, Pick tag, UUID by) { tagItem(tenant, "audit_workpaper_files", "WORKPAPER", id, tag, by); }

    @Transactional
    public void tagFinding(TenantId tenant, UUID id, Pick tag, UUID by) { tagItem(tenant, "audit_findings", "FINDING", id, tag, by); }

    private void tagItem(TenantId tenant, String table, String kind, UUID id, Pick tag, UUID by) {
        UUID t = tenant.getValue();
        List<UUID> eng = jdbc.queryForList("SELECT engagement_id FROM " + table + " WHERE tenant_id = ? AND id = ?", UUID.class, t, id);
        if (eng.isEmpty()) throw new ResourceNotFoundException(kind.equals("WORKPAPER") ? "Workpaper file" : "Finding", id.toString());
        String closed = EntityScopeRules.engagementProblem(engagementStatus(t, eng.get(0)));
        if (closed != null) throw bad("The engagement is closed; its entity tags cannot be changed.");
        if (tag != null) check(List.of(tag), t);
        List<Pick> scope = jdbc.query("SELECT legal_entity_id, business_unit_id FROM audit_engagement_scope WHERE tenant_id = ? AND engagement_id = ? AND removed_at IS NULL",
                (rs, i) -> new Pick((UUID) rs.getObject(1), (UUID) rs.getObject(2)), t, eng.get(0));
        String problem = EntityScopeRules.tagProblem(tag, scope);
        if (problem != null) throw bad(problem);
        jdbc.update("UPDATE " + table + " SET legal_entity_id = ?, business_unit_id = ? WHERE tenant_id = ? AND id = ?", tag == null ? null : tag.legalEntityId(), tag == null ? null : tag.businessUnitId(), t, id);
        trail.record(tenant, "AUDIT_" + kind + "_ENTITY_TAG_CHANGED", "AUDIT_" + kind, id, Map.of(), tag == null ? Map.of("cleared", true) : Map.of("legalEntityId", tag.legalEntityId().toString(), "businessUnitId", String.valueOf(tag.businessUnitId())));
    }

    private List<Pick> taggedPicks(UUID t, UUID engagementId) {
        List<Pick> out = new java.util.ArrayList<>(jdbc.query("SELECT legal_entity_id, business_unit_id FROM audit_workpaper_files WHERE tenant_id = ? AND engagement_id = ? AND deleted_at IS NULL AND legal_entity_id IS NOT NULL",
                (rs, i) -> new Pick((UUID) rs.getObject(1), (UUID) rs.getObject(2)), t, engagementId));
        out.addAll(jdbc.query("SELECT legal_entity_id, business_unit_id FROM audit_findings WHERE tenant_id = ? AND engagement_id = ? AND legal_entity_id IS NOT NULL",
                (rs, i) -> new Pick((UUID) rs.getObject(1), (UUID) rs.getObject(2)), t, engagementId));
        return out;
    }

    private static Tag tag(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Tag(rs.getString(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), rs.getString(5), (UUID) rs.getObject(6), rs.getString(7));
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------------------------

    private String modeOf(UUID t, UUID id) {
        List<String> m = jdbc.queryForList("SELECT entity_scope FROM audit_universe_entries WHERE tenant_id = ? AND id = ?", String.class, t, id);
        if (m.isEmpty()) throw new ResourceNotFoundException("Universe item", id.toString());
        return m.get(0);
    }

    private String engagementStatus(UUID t, UUID id) {
        List<String> s = jdbc.queryForList("SELECT status FROM audit_engagements WHERE tenant_id = ? AND id = ?", String.class, t, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", id.toString());
        return s.get(0);
    }

    private List<Line> lines(String table, String key, UUID t, UUID id, boolean activeOnly) {
        return jdbc.query("SELECT l.legal_entity_id, e.legal_name, l.business_unit_id, b.name FROM " + table + " l JOIN legal_entities e ON e.id = l.legal_entity_id LEFT JOIN business_units b ON b.id = l.business_unit_id "
                + "WHERE l.tenant_id = ? AND l." + key + " = ?" + (activeOnly ? " AND l.removed_at IS NULL" : "") + " ORDER BY lower(e.legal_name), lower(coalesce(b.name, ''))",
                (rs, i) -> new Line((UUID) rs.getObject(1), rs.getString(2), (UUID) rs.getObject(3), rs.getString(4)), t, id);
    }

    private void check(List<Pick> list, UUID t) {
        Set<UUID> entities = new HashSet<>(jdbc.queryForList("SELECT id FROM legal_entities WHERE tenant_id = ?", UUID.class, t));
        Map<UUID, UUID> units = new HashMap<>();
        jdbc.query("SELECT id, legal_entity_id FROM business_units WHERE tenant_id = ?", rs -> { units.put((UUID) rs.getObject(1), (UUID) rs.getObject(2)); }, t);
        List<String> p = EntityScopeRules.problems(list, entities, units);
        if (!p.isEmpty()) throw bad(String.join(" ", p));
    }

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "AUDIT_ENTITY_SCOPE_INVALID"); }
}
