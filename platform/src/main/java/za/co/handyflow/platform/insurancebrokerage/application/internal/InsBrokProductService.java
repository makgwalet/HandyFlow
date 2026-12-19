package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The insurer product list: which products an insurer offers, by type of cover. A name and a note only: nothing is priced, no eligibility or
 * underwriting rule is kept and nothing is checked against the insurer. A product is switched off, never deleted, so quotes that name it stay readable.
 */
@Service
@RequiredArgsConstructor
public class InsBrokProductService {

    private final JdbcTemplate jdbc;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, UUID insurerId, boolean activeOnly) {
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT p.id, p.insurer_id AS \"insurerId\", i.name AS \"insurerName\", p.name, p.line_of_business AS \"lineOfBusiness\", p.notes, p.active "
                + "FROM insbrok_products p JOIN insbrok_insurers i ON i.id = p.insurer_id AND i.tenant_id = p.tenant_id WHERE p.tenant_id = ? ";
        if (insurerId != null) { sql += "AND p.insurer_id = ? "; args.add(insurerId); }
        if (activeOnly) sql += "AND p.active ";
        return jdbc.queryForList(sql + "ORDER BY i.name, p.name LIMIT 1000", args.toArray());
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID insurerId, String name, String line, String notes, UUID userId) {
        InsBrokRules.requireProduct(name, line, notes);
        requireInsurer(tenantId, insurerId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_products (id, tenant_id, insurer_id, name, line_of_business, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), insurerId, name.trim(), line, notes == null || notes.isBlank() ? null : notes.trim(), userId);
        history.record(tenantId, "PRODUCT", id, "PRODUCT_ADDED", "Product added");
        return id;
    }

    /** Changes the name, type of cover and note. The insurer stays as it was. */
    @Transactional
    public void update(TenantId tenantId, UUID id, String name, String line, String notes) {
        InsBrokRules.requireProduct(name, line, notes);
        int n = jdbc.update("UPDATE insbrok_products SET name = ?, line_of_business = ?, notes = ? WHERE tenant_id = ? AND id = ?",
                name.trim(), line, notes == null || notes.isBlank() ? null : notes.trim(), tenantId.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("InsBrokProduct", id.toString());
        history.record(tenantId, "PRODUCT", id, "PRODUCT_EDITED", "Product edited");
    }

    @Transactional
    public void setActive(TenantId tenantId, UUID id, boolean active) {
        int n = jdbc.update("UPDATE insbrok_products SET active = ? WHERE tenant_id = ? AND id = ?", active, tenantId.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("InsBrokProduct", id.toString());
        history.record(tenantId, "PRODUCT", id, active ? "PRODUCT_ON" : "PRODUCT_OFF", "Product switched " + (active ? "on" : "off"));
    }

    private void requireInsurer(TenantId tenantId, UUID insurerId) {
        Integer n = insurerId == null ? 0 : jdbc.queryForObject("SELECT count(*) FROM insbrok_insurers WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), insurerId);
        if (n == null || n == 0) throw new IllegalArgumentException("Choose one of your insurers");
    }
}
