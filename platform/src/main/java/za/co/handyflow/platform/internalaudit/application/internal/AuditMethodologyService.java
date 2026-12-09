package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/** Versioned methodology, its requirements, and each engagement's record against the version it follows (V1140). */
@Service
@RequiredArgsConstructor
public class AuditMethodologyService {
    public record VersionRow(UUID id, String label, String title, String summary, String status, int requirements, UUID createdBy, String publishedAt, String retiredAt) {}
    public record ItemRow(UUID id, String reference, String title, String requirement, String standardReference, String stage, int sortOrder) {}
    public record VersionView(VersionRow version, List<ItemRow> items) {}
    public record CheckRow(UUID itemId, String reference, String title, String requirement, String standardReference, String stage, String outcome, String note, String checkedBy, String checkedAt) {}
    public record EngagementView(UUID engagementId, VersionRow version, List<CheckRow> items, MethodologyRules.Progress progress, boolean pinned) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private static void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, MethodologyRules.INVALID_CODE); }
    private static void state(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, MethodologyRules.STATE_CODE); }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static final String VERSION_SELECT = """
            SELECT v.id, v.version_label, v.title, v.summary, v.status, (SELECT count(*) FROM audit_methodology_items i WHERE i.version_id = v.id), v.created_by, v.published_at::text, v.retired_at::text
              FROM audit_methodology_versions v """;
    private static VersionRow versionRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new VersionRow((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), (UUID) rs.getObject(7), rs.getString(8), rs.getString(9));
    }
    private VersionRow version(UUID t, UUID id) {
        return jdbc.query(VERSION_SELECT + " WHERE v.tenant_id = ? AND v.id = ?", AuditMethodologyService::versionRow, t, id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditMethodologyVersion", id.toString()));
    }
    private List<ItemRow> items(UUID versionId) {
        return jdbc.query("SELECT id, reference, title, requirement, standard_reference, stage, sort_order FROM audit_methodology_items WHERE version_id = ? ORDER BY sort_order, reference",
                (rs, i) -> new ItemRow((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getInt(7)), versionId);
    }

    @Transactional(readOnly = true)
    public List<VersionRow> versions(TenantId tenant) {
        return jdbc.query(VERSION_SELECT + " WHERE v.tenant_id = ? ORDER BY v.created_at DESC", AuditMethodologyService::versionRow, tenant.getValue());
    }

    @Transactional(readOnly = true)
    public VersionView get(TenantId tenant, UUID id) { return new VersionView(version(tenant.getValue(), id), items(id)); }

    /** A new draft. With {@code copyFrom} the requirements of that version are copied in, which is how a new version of the manual starts. */
    @Transactional
    public VersionView create(TenantId tenant, String label, String title, String summary, UUID copyFrom, UUID by) {
        UUID t = tenant.getValue();
        bad(MethodologyRules.versionProblem(label, title, summary));
        if (jdbc.queryForObject("SELECT count(*) FROM audit_methodology_versions WHERE tenant_id = ? AND version_label = ?", Integer.class, t, label.trim()) > 0)
            throw new HandyFlowException("A version called " + label.trim() + " already exists.", HttpStatus.CONFLICT, MethodologyRules.STATE_CODE);
        if (copyFrom != null) version(t, copyFrom);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO audit_methodology_versions (id, tenant_id, version_label, title, summary, created_by) VALUES (?, ?, ?, ?, ?, ?)", id, t, label.trim(), title.trim(), clean(summary), by);
        if (copyFrom != null)
            jdbc.update("INSERT INTO audit_methodology_items (tenant_id, version_id, reference, title, requirement, standard_reference, stage, sort_order) "
                    + "SELECT tenant_id, ?, reference, title, requirement, standard_reference, stage, sort_order FROM audit_methodology_items WHERE version_id = ?", id, copyFrom);
        trail.record(tenant, "AUDIT_METHODOLOGY_CREATED", "AUDIT_METHODOLOGY", id, null, Map.of("label", label.trim(), "copiedFrom", String.valueOf(copyFrom)));
        return get(tenant, id);
    }

    @Transactional
    public VersionView update(TenantId tenant, UUID id, String label, String title, String summary, UUID by) {
        UUID t = tenant.getValue();
        VersionRow v = version(t, id);
        state(MethodologyRules.editProblem(v.status()));
        bad(MethodologyRules.versionProblem(label, title, summary));
        if (!label.trim().equals(v.label()) && jdbc.queryForObject("SELECT count(*) FROM audit_methodology_versions WHERE tenant_id = ? AND version_label = ?", Integer.class, t, label.trim()) > 0)
            throw new HandyFlowException("A version called " + label.trim() + " already exists.", HttpStatus.CONFLICT, MethodologyRules.STATE_CODE);
        jdbc.update("UPDATE audit_methodology_versions SET version_label = ?, title = ?, summary = ? WHERE id = ?", label.trim(), title.trim(), clean(summary), id);
        trail.record(tenant, "AUDIT_METHODOLOGY_EDITED", "AUDIT_METHODOLOGY", id, Map.of("label", v.label(), "title", v.title()), Map.of("label", label.trim(), "title", title.trim()));
        return get(tenant, id);
    }

    @Transactional
    public VersionView addItem(TenantId tenant, UUID versionId, String reference, String title, String requirement, String standardRef, String stage, UUID by) {
        UUID t = tenant.getValue();
        state(MethodologyRules.editProblem(version(t, versionId).status()));
        bad(MethodologyRules.itemProblem(reference, title, requirement, standardRef, stage));
        if (jdbc.queryForObject("SELECT count(*) FROM audit_methodology_items WHERE version_id = ? AND reference = ?", Integer.class, versionId, reference.trim()) > 0)
            throw new HandyFlowException("Reference " + reference.trim() + " is already used in this version.", HttpStatus.CONFLICT, MethodologyRules.STATE_CODE);
        int next = jdbc.queryForObject("SELECT COALESCE(max(sort_order), 0) + 10 FROM audit_methodology_items WHERE version_id = ?", Integer.class, versionId);
        jdbc.update("INSERT INTO audit_methodology_items (tenant_id, version_id, reference, title, requirement, standard_reference, stage, sort_order) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                t, versionId, reference.trim(), title.trim(), clean(requirement), clean(standardRef), stage, next);
        trail.record(tenant, "AUDIT_METHODOLOGY_ITEM_ADDED", "AUDIT_METHODOLOGY", versionId, null, Map.of("reference", reference.trim(), "stage", stage));
        return get(tenant, versionId);
    }

    @Transactional
    public VersionView updateItem(TenantId tenant, UUID versionId, UUID itemId, String reference, String title, String requirement, String standardRef, String stage, UUID by) {
        UUID t = tenant.getValue();
        state(MethodologyRules.editProblem(version(t, versionId).status()));
        bad(MethodologyRules.itemProblem(reference, title, requirement, standardRef, stage));
        if (jdbc.queryForObject("SELECT count(*) FROM audit_methodology_items WHERE version_id = ? AND reference = ? AND id <> ?", Integer.class, versionId, reference.trim(), itemId) > 0)
            throw new HandyFlowException("Reference " + reference.trim() + " is already used in this version.", HttpStatus.CONFLICT, MethodologyRules.STATE_CODE);
        int n = jdbc.update("UPDATE audit_methodology_items SET reference = ?, title = ?, requirement = ?, standard_reference = ?, stage = ? WHERE id = ? AND version_id = ? AND tenant_id = ?",
                reference.trim(), title.trim(), clean(requirement), clean(standardRef), stage, itemId, versionId, t);
        if (n == 0) throw new ResourceNotFoundException("AuditMethodologyItem", itemId.toString());
        trail.record(tenant, "AUDIT_METHODOLOGY_ITEM_EDITED", "AUDIT_METHODOLOGY", versionId, null, Map.of("reference", reference.trim()));
        return get(tenant, versionId);
    }

    @Transactional
    public VersionView removeItem(TenantId tenant, UUID versionId, UUID itemId, UUID by) {
        UUID t = tenant.getValue();
        state(MethodologyRules.editProblem(version(t, versionId).status()));
        int n = jdbc.update("DELETE FROM audit_methodology_items WHERE id = ? AND version_id = ? AND tenant_id = ?", itemId, versionId, t);
        if (n == 0) throw new ResourceNotFoundException("AuditMethodologyItem", itemId.toString());
        trail.record(tenant, "AUDIT_METHODOLOGY_ITEM_REMOVED", "AUDIT_METHODOLOGY", versionId, Map.of("itemId", itemId.toString()), null);
        return get(tenant, versionId);
    }

    /** Publishes a draft and retires the version that was published before it. Engagements already following the earlier one keep it. */
    @Transactional
    public VersionView publish(TenantId tenant, UUID id, UUID by) {
        UUID t = tenant.getValue();
        VersionRow v = version(t, id);
        state(MethodologyRules.publishProblem(v.status(), v.requirements()));
        jdbc.update("UPDATE audit_methodology_versions SET status = 'RETIRED', retired_at = now() WHERE tenant_id = ? AND status = 'PUBLISHED'", t);
        jdbc.update("UPDATE audit_methodology_versions SET status = 'PUBLISHED', published_by = ?, published_at = now() WHERE id = ?", by, id);
        trail.record(tenant, "AUDIT_METHODOLOGY_PUBLISHED", "AUDIT_METHODOLOGY", id, Map.of("status", "DRAFT"), Map.of("status", "PUBLISHED", "label", v.label()));
        return get(tenant, id);
    }

    @Transactional
    public void delete(TenantId tenant, UUID id, UUID by) {
        UUID t = tenant.getValue();
        VersionRow v = version(t, id);
        state(MethodologyRules.editProblem(v.status()));
        jdbc.update("DELETE FROM audit_methodology_items WHERE version_id = ?", id);
        jdbc.update("DELETE FROM audit_methodology_versions WHERE id = ?", id);
        trail.record(tenant, "AUDIT_METHODOLOGY_DELETED", "AUDIT_METHODOLOGY", id, Map.of("label", v.label()), null);
    }

    // ---- engagement side ----

    @Transactional(readOnly = true)
    public EngagementView forEngagement(TenantId tenant, UUID engagementId) {
        UUID t = tenant.getValue();
        List<UUID> pin = jdbc.queryForList("SELECT version_id FROM audit_engagement_methodology WHERE tenant_id = ? AND engagement_id = ?", UUID.class, t, engagementId);
        if (pin.isEmpty()) return new EngagementView(engagementId, null, List.of(), MethodologyRules.progress(List.of(), Map.of()), false);
        UUID vid = pin.get(0);
        Map<UUID, String[]> checks = new HashMap<>();
        jdbc.query("""
                SELECT c.item_id, c.outcome, c.note, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), c.checked_at::text
                  FROM audit_engagement_methodology_checks c LEFT JOIN users u ON u.id = c.checked_by WHERE c.tenant_id = ? AND c.engagement_id = ?""",
                rs -> { checks.put((UUID) rs.getObject(1), new String[]{rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)}); }, t, engagementId);
        List<CheckRow> rows = new ArrayList<>();
        Map<String, String> outcomes = new HashMap<>();
        List<String> ids = new ArrayList<>();
        for (ItemRow i : items(vid)) {
            String[] c = checks.get(i.id());
            rows.add(new CheckRow(i.id(), i.reference(), i.title(), i.requirement(), i.standardReference(), i.stage(), c == null ? null : c[0], c == null ? null : c[1], c == null ? null : c[2], c == null ? null : c[3]));
            ids.add(i.id().toString());
            if (c != null) outcomes.put(i.id().toString(), c[0]);
        }
        return new EngagementView(engagementId, version(t, vid), rows, MethodologyRules.progress(ids, outcomes), true);
    }

    @Transactional(readOnly = true)
    public boolean closeGateOn(UUID tenant) {
        List<Boolean> r = jdbc.queryForList("SELECT require_methodology_complete FROM audit_access_settings WHERE tenant_id = ?", Boolean.class, tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    @Transactional
    public void setCloseGate(TenantId tenant, boolean on, UUID by) {
        boolean before = closeGateOn(tenant.getValue());
        jdbc.update("INSERT INTO audit_access_settings (tenant_id, require_methodology_complete, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET require_methodology_complete = EXCLUDED.require_methodology_complete, updated_by = EXCLUDED.updated_by, updated_at = now()", tenant.getValue(), on, by);
        trail.record(tenant, "AUDIT_METHODOLOGY_CLOSE_GATE_CHANGED", "AUDIT_SETTINGS", tenant.getValue(), Map.of("requireComplete", before), Map.of("requireComplete", on));
    }

    /** Throws 409 when the switch is on and the engagement still has requirements with no outcome. */
    @Transactional(readOnly = true)
    public void requireCompleteToClose(TenantId tenant, UUID engagementId) {
        if (!closeGateOn(tenant.getValue())) return;
        EngagementView v = forEngagement(tenant, engagementId);
        String problem = MethodologyRules.closeProblem(true, v.pinned(), v.progress().open());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, MethodologyRules.CLOSE_CODE);
    }

    /** Pins the engagement to a version. Used by the person choosing it and, when fieldwork starts, by the system for an engagement not yet pinned. */
    @Transactional
    public EngagementView pin(TenantId tenant, UUID engagementId, UUID versionId, UUID by) {
        UUID t = tenant.getValue();
        VersionRow v = version(t, versionId);
        boolean hasChecks = jdbc.queryForObject("SELECT count(*) FROM audit_engagement_methodology_checks WHERE engagement_id = ?", Integer.class, engagementId) > 0;
        state(MethodologyRules.pinProblem(v.status(), hasChecks));
        jdbc.update("INSERT INTO audit_engagement_methodology (engagement_id, tenant_id, version_id, pinned_by, pinned_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (engagement_id) DO UPDATE SET version_id = EXCLUDED.version_id, pinned_by = EXCLUDED.pinned_by, pinned_at = now()", engagementId, t, versionId, by);
        trail.record(tenant, "AUDIT_ENGAGEMENT_METHODOLOGY_PINNED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("version", v.label()));
        return forEngagement(tenant, engagementId);
    }

    /** When fieldwork starts: follow the published version unless the engagement already follows one. Does nothing when no version is published. */
    @Transactional
    public void pinIfMissing(TenantId tenant, UUID engagementId, UUID by) {
        UUID t = tenant.getValue();
        if (!jdbc.queryForList("SELECT 1 FROM audit_engagement_methodology WHERE engagement_id = ?", Integer.class, engagementId).isEmpty()) return;
        List<UUID> published = jdbc.queryForList("SELECT id FROM audit_methodology_versions WHERE tenant_id = ? AND status = 'PUBLISHED'", UUID.class, t);
        if (!published.isEmpty()) pin(tenant, engagementId, published.get(0), by);
    }

    /** Outcome null (or "OPEN") clears the record for that requirement. */
    @Transactional
    public EngagementView record(TenantId tenant, UUID engagementId, UUID itemId, String outcome, String note, UUID by) {
        UUID t = tenant.getValue();
        List<UUID> pin = jdbc.queryForList("SELECT version_id FROM audit_engagement_methodology WHERE tenant_id = ? AND engagement_id = ?", UUID.class, t, engagementId);
        if (pin.isEmpty()) throw new HandyFlowException("This engagement is not following a methodology version yet.", HttpStatus.CONFLICT, MethodologyRules.STATE_CODE);
        if (jdbc.queryForList("SELECT 1 FROM audit_methodology_items WHERE id = ? AND version_id = ?", Integer.class, itemId, pin.get(0)).isEmpty())
            throw new ResourceNotFoundException("AuditMethodologyItem", itemId.toString());
        List<String> was = jdbc.queryForList("SELECT outcome FROM audit_engagement_methodology_checks WHERE engagement_id = ? AND item_id = ?", String.class, engagementId, itemId);
        if (outcome == null || "OPEN".equals(outcome)) {
            jdbc.update("DELETE FROM audit_engagement_methodology_checks WHERE engagement_id = ? AND item_id = ?", engagementId, itemId);
        } else {
            bad(MethodologyRules.checkProblem(outcome, note));
            jdbc.update("INSERT INTO audit_engagement_methodology_checks (engagement_id, item_id, tenant_id, outcome, note, checked_by, checked_at) VALUES (?, ?, ?, ?, ?, ?, now()) "
                    + "ON CONFLICT (engagement_id, item_id) DO UPDATE SET outcome = EXCLUDED.outcome, note = EXCLUDED.note, checked_by = EXCLUDED.checked_by, checked_at = now()", engagementId, itemId, t, outcome, clean(note), by);
        }
        trail.record(tenant, "AUDIT_ENGAGEMENT_METHODOLOGY_RECORDED", "AUDIT_ENGAGEMENT", engagementId, Map.of("itemId", itemId.toString(), "outcome", was.isEmpty() ? "OPEN" : was.get(0)),
                Map.of("itemId", itemId.toString(), "outcome", outcome == null ? "OPEN" : outcome));
        return forEngagement(tenant, engagementId);
    }
}
