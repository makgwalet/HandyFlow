package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The firm's methodology library: audit programmes and workpaper templates in versions. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class MethodologyService {

    public record Row(UUID id, String kind, String name, String description, Integer publishedVersion, boolean hasDraft) {}
    public record Procedure(UUID id, int seq, String title, String objective, String assertion, String testType) {}
    public record Version(UUID id, int version, String status, String body, UUID createdBy, OffsetDateTime publishedAt, List<Procedure> procedures) {}
    public record Detail(Row template, List<Version> versions) {}
    public record NewProcedure(String title, String objective, String assertion, String testType) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Row> list(TenantId t) {
        return jdbc.query("SELECT m.id, m.kind, m.name, m.description, "
                        + "(SELECT v.version FROM ap_method_versions v WHERE v.template_id = m.id AND v.status = 'PUBLISHED'), "
                        + "EXISTS (SELECT 1 FROM ap_method_versions v WHERE v.template_id = m.id AND v.status = 'DRAFT') "
                        + "FROM ap_method_templates m WHERE m.tenant_id = ? ORDER BY m.kind, lower(m.name)",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), (Integer) rs.getObject(5), rs.getBoolean(6)), t.getValue());
    }

    public record Imported(int added, int skipped) {}

    /** Adds the bundled starters as unpublished drafts, leaving any template the firm already has under the same name untouched. */
    @Transactional
    public Imported importStarters(TenantId t, UUID by) {
        int added = 0, skipped = 0;
        for (MethodologyStarters.Starter st : MethodologyStarters.ALL) {
            Integer exists = jdbc.queryForObject("SELECT count(*) FROM ap_method_templates WHERE tenant_id = ? AND kind = ? AND lower(name) = lower(?)", Integer.class, t.getValue(), st.kind(), st.name());
            if (exists != null && exists > 0) { skipped++; continue; }
            Detail d = create(t, st.kind(), st.name(), st.description(), by);
            UUID templateId = d.template().id(), versionId = d.versions().get(0).id();
            if (st.body() != null) setBody(t, templateId, versionId, st.body());
            for (MethodologyStarters.Proc x : st.procedures()) addProcedure(t, templateId, versionId, new NewProcedure(x.title(), x.objective(), x.assertion(), x.testType()));
            added++;
        }
        return new Imported(added, skipped);
    }

    @Transactional
    public Detail create(TenantId t, String kind, String name, String description, UUID by) {
        bad(MethodologyRules.kindProblem(kind));
        bad(AuditPracticeRules.nameProblem("template", name, 200));
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_method_templates (id, tenant_id, kind, name, description, created_by) VALUES (?,?,?,?,?,?)", id, t.getValue(), kind, name.trim(), blank(description), by);
        } catch (DataIntegrityViolationException e) {
            throw new HandyFlowException("A template with that name already exists", HttpStatus.CONFLICT, "ALREADY_EXISTS");
        }
        jdbc.update("INSERT INTO ap_method_versions (tenant_id, template_id, version, created_by) VALUES (?,?,1,?)", t.getValue(), id, by);
        return detail(t, id);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID id) {
        List<Row> rows = list(t).stream().filter(r -> r.id().equals(id)).toList();
        if (rows.isEmpty()) throw new ResourceNotFoundException("Template", id.toString());
        List<Version> versions = jdbc.query("SELECT id, version, status, body, created_by, published_at FROM ap_method_versions WHERE tenant_id = ? AND template_id = ? ORDER BY version DESC",
                (rs, i) -> new Version(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getObject(6, OffsetDateTime.class), List.of()), t.getValue(), id);
        List<Version> full = versions.stream().map(v -> new Version(v.id(), v.version(), v.status(), v.body(), v.createdBy(), v.publishedAt(), procedures(t, v.id()))).toList();
        return new Detail(rows.get(0), full);
    }

    private List<Procedure> procedures(TenantId t, UUID versionId) {
        return jdbc.query("SELECT id, seq, title, objective, assertion, test_type FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ? ORDER BY seq",
                (rs, i) -> new Procedure(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t.getValue(), versionId);
    }

    /** Starts the next version as a draft, copying the latest version's content. Only one draft exists at a time. */
    @Transactional
    public Detail newVersion(TenantId t, UUID templateId, UUID by) {
        Detail d = detail(t, templateId);
        if (d.versions().stream().anyMatch(v -> "DRAFT".equals(v.status()))) throw conflict("There is already a draft; publish it or remove it first");
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-method:" + templateId);
        Version latest = d.versions().get(0);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_method_versions (id, tenant_id, template_id, version, body, created_by) VALUES (?,?,?,?,?,?)", id, t.getValue(), templateId, latest.version() + 1, latest.body(), by);
        jdbc.update("INSERT INTO ap_method_procedures (tenant_id, version_id, seq, title, objective, assertion, test_type) "
                + "SELECT tenant_id, ?, seq, title, objective, assertion, test_type FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ?", id, t.getValue(), latest.id());
        return detail(t, templateId);
    }

    @Transactional
    public Detail setBody(TenantId t, UUID templateId, UUID versionId, String body) {
        Version v = version(t, templateId, versionId);
        bad(MethodologyRules.editProblem(v.status()));
        bad(MethodologyRules.bodyProblem(body));
        jdbc.update("UPDATE ap_method_versions SET body = ? WHERE tenant_id = ? AND id = ?", body.trim(), t.getValue(), versionId);
        return detail(t, templateId);
    }

    @Transactional
    public Detail addProcedure(TenantId t, UUID templateId, UUID versionId, NewProcedure p) {
        Version v = version(t, templateId, versionId);
        bad(MethodologyRules.editProblem(v.status()));
        bad(MethodologyRules.procedureProblem(p.title(), p.assertion(), p.testType()));
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ?", Integer.class, t.getValue(), versionId);
        jdbc.update("INSERT INTO ap_method_procedures (tenant_id, version_id, seq, title, objective, assertion, test_type) VALUES (?,?,?,?,?,?,?)",
                t.getValue(), versionId, next, p.title().trim(), blank(p.objective()), blank(p.assertion()), blank(p.testType()));
        return detail(t, templateId);
    }

    @Transactional
    public Detail removeProcedure(TenantId t, UUID templateId, UUID versionId, UUID procedureId) {
        Version v = version(t, templateId, versionId);
        bad(MethodologyRules.editProblem(v.status()));
        int n = jdbc.update("DELETE FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ? AND id = ?", t.getValue(), versionId, procedureId);
        if (n == 0) throw new ResourceNotFoundException("Procedure", procedureId.toString());
        return detail(t, templateId);
    }

    /** A second person with an approving role publishes the draft; the earlier published version is retired. */
    @Transactional
    public Detail publish(TenantId t, UUID templateId, UUID versionId, UUID by) {
        Detail d = detail(t, templateId);
        Version v = d.versions().stream().filter(x -> x.id().equals(versionId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Version", versionId.toString()));
        if (!"DRAFT".equals(v.status())) throw conflict("Only a draft can be published");
        bad(MethodologyRules.publishContentProblem(d.template().kind(), v.procedures().size(), v.body()));
        List<String> roles = jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND user_id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), by);
        bad(MethodologyRules.publishApproverProblem(v.createdBy(), by, roles));
        jdbc.update("UPDATE ap_method_versions SET status = 'RETIRED' WHERE tenant_id = ? AND template_id = ? AND status = 'PUBLISHED'", t.getValue(), templateId);
        jdbc.update("UPDATE ap_method_versions SET status = 'PUBLISHED', published_by = ?, published_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), versionId);
        return detail(t, templateId);
    }

    /** Removes a draft that was never published (a published version is never deleted). */
    @Transactional
    public Detail removeDraft(TenantId t, UUID templateId, UUID versionId) {
        Version v = version(t, templateId, versionId);
        bad(MethodologyRules.editProblem(v.status()));
        if (v.version() == 1) throw conflict("The first version of a template cannot be removed");
        jdbc.update("DELETE FROM ap_method_procedures WHERE tenant_id = ? AND version_id = ?", t.getValue(), versionId);
        jdbc.update("DELETE FROM ap_method_versions WHERE tenant_id = ? AND template_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), templateId, versionId);
        return detail(t, templateId);
    }

    private Version version(TenantId t, UUID templateId, UUID versionId) {
        return detail(t, templateId).versions().stream().filter(x -> x.id().equals(versionId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Version", versionId.toString()));
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static HandyFlowException conflict(String message) { return new HandyFlowException(message, HttpStatus.CONFLICT, "STATE"); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
