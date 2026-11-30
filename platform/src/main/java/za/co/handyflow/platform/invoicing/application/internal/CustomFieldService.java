package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.CustomFieldRules.Def;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The fields a company adds to its quotes and invoices, and the values on each document. */
@Service("invoicingCustomFieldService")
@RequiredArgsConstructor
public class CustomFieldService {

    private final JdbcTemplate jdbc;

    public record Field(UUID id, String appliesTo, String label, String type, boolean required, boolean print, int sortOrder, boolean active) {}

    @Transactional(readOnly = true)
    public List<Field> fields(TenantId tenantId, String appliesTo, boolean activeOnly) {
        return jdbc.query("SELECT id, applies_to, label, field_type, required, print, sort_order, active FROM inv_custom_field WHERE tenant_id = ? AND applies_to = ?"
                        + (activeOnly ? " AND active" : "") + " ORDER BY sort_order, created_at",
                (rs, i) -> new Field(rs.getObject("id", UUID.class), rs.getString("applies_to"), rs.getString("label"), rs.getString("field_type"),
                        rs.getBoolean("required"), rs.getBoolean("print"), rs.getInt("sort_order"), rs.getBoolean("active")),
                tenantId.getValue(), appliesTo);
    }

    @Transactional
    public Field create(TenantId tenantId, String appliesTo, String label, String type, boolean required, boolean print) {
        String problem = CustomFieldRules.defProblem(appliesTo, type, label);
        if (problem != null) throw new IllegalArgumentException(problem);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM inv_custom_field WHERE tenant_id = ? AND applies_to = ? AND active", Integer.class, tenantId.getValue(), appliesTo);
        if (n != null && n >= CustomFieldRules.MAX_FIELDS) throw new IllegalArgumentException("At most " + CustomFieldRules.MAX_FIELDS + " fields for " + appliesTo.toLowerCase() + "s.");
        UUID id = UUID.randomUUID();
        int order = n == null ? 0 : n;
        jdbc.update("INSERT INTO inv_custom_field (id, tenant_id, applies_to, label, field_type, required, print, sort_order) VALUES (?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), appliesTo, label.trim(), type, required, print, order);
        return new Field(id, appliesTo, label.trim(), type, required, print, order, true);
    }

    /** The type cannot change once values exist; the name, whether it is required or printed, and whether it is in use can. */
    @Transactional
    public void update(TenantId tenantId, UUID id, String label, boolean required, boolean print, boolean active) {
        String problem = CustomFieldRules.labelProblem(label);
        if (problem != null) throw new IllegalArgumentException(problem);
        int n = jdbc.update("UPDATE inv_custom_field SET label = ?, required = ?, print = ?, active = ? WHERE id = ? AND tenant_id = ?",
                label.trim(), required, print, active, id, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Field", id.toString());
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> values(TenantId tenantId, UUID documentId) {
        Map<UUID, String> out = new LinkedHashMap<>();
        jdbc.query("SELECT field_id, value FROM inv_custom_value WHERE tenant_id = ? AND document_id = ?",
                rs -> { out.put(rs.getObject("field_id", UUID.class), rs.getString("value")); }, tenantId.getValue(), documentId);
        return out;
    }

    @Transactional
    public void saveValues(TenantId tenantId, String appliesTo, UUID documentId, Map<UUID, String> values) {
        requireDocument(tenantId, appliesTo, documentId);
        List<Def> defs = fields(tenantId, appliesTo, false).stream()
                .map(f -> new Def(f.id(), f.label(), f.type(), f.required(), f.print(), f.active())).toList();
        String problem = CustomFieldRules.check(defs, values);
        if (problem != null) throw new IllegalArgumentException(problem);
        jdbc.update("DELETE FROM inv_custom_value WHERE tenant_id = ? AND document_id = ?", tenantId.getValue(), documentId);
        if (values != null) values.forEach((fid, v) -> {
            if (v != null && !v.isBlank())
                jdbc.update("INSERT INTO inv_custom_value (tenant_id, document_id, field_id, value) VALUES (?,?,?,?)", tenantId.getValue(), documentId, fid, v.trim());
        });
    }

    /** The "Label: value" lines to print on this document. */
    @Transactional(readOnly = true)
    public List<String> printLines(TenantId tenantId, String appliesTo, UUID documentId) {
        List<Def> defs = fields(tenantId, appliesTo, true).stream()
                .map(f -> new Def(f.id(), f.label(), f.type(), f.required(), f.print(), f.active())).toList();
        if (defs.stream().noneMatch(Def::print)) return List.of();
        return CustomFieldRules.printLines(defs, values(tenantId, documentId));
    }

    private void requireDocument(TenantId tenantId, String appliesTo, UUID documentId) {
        String table = "INVOICE".equals(appliesTo) ? "invoices" : "quotes";
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, documentId, tenantId.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException(appliesTo.equals("INVOICE") ? "Invoice" : "Quote", documentId.toString());
    }
}
