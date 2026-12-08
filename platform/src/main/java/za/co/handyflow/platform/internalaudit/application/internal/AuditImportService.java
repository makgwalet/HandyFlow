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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Journals and bank payments imported from a CSV file (V1155). Imported rows are read only by the company's own monitoring rules. */
@Service
@RequiredArgsConstructor
public class AuditImportService {

    public record Batch(UUID id, String kind, String fileName, int rows, String note, String importedBy, Instant importedAt) {}
    public record Sample(int rowNo, String date, String number, String amount, String type, String description, String reference) {}
    public record Preview(boolean ok, int rows, List<String> errors, boolean tooManyErrors, List<Sample> samples) {}

    static final String NOTICE = "Imported rows are read only by your own monitoring rules, not by the built-in ones, because a file does not say who created or posted an entry. They are what the file says; nobody has checked them against the books.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public String notice() { return NOTICE; }

    @Transactional(readOnly = true)
    public List<Batch> batches(TenantId tenant) {
        return jdbc.query("""
                SELECT b.id, b.kind, b.file_name, b.row_count, b.note, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), b.imported_at
                  FROM audit_import_batches b LEFT JOIN users u ON u.id = b.imported_by WHERE b.tenant_id = ? ORDER BY b.imported_at DESC LIMIT 200""",
                (rs, i) -> new Batch((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant()), tenant.getValue());
    }

    /** Reads the file and reports what it would import. Nothing is stored. */
    public Preview preview(String kind, String csv, LocalDate today) {
        ImportRules.Parsed p = ImportRules.parse(kind, csv, today);
        List<Sample> samples = p.rows().stream().limit(5).map(r -> new Sample(r.rowNo(), r.date().toString(), r.number(), r.amount().toPlainString(), r.type(), r.description(), r.reference())).toList();
        return new Preview(p.ok(), p.rows().size(), p.errors(), p.tooManyErrors(), samples);
    }

    @Transactional
    public List<Batch> commit(TenantId tenant, String kind, String fileName, String csv, String note, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        ImportRules.Parsed p = ImportRules.parse(kind, csv, today);
        int stored = jdbc.queryForObject("SELECT COALESCE(sum(row_count), 0) FROM audit_import_batches WHERE tenant_id = ?", Integer.class, t);
        String problem = ImportRules.commitProblem(p, fileName, stored);
        if (problem != null) throw new HandyFlowException(p.errors().isEmpty() ? problem : problem + " " + p.errors().get(0), HttpStatus.BAD_REQUEST, ImportRules.CODE);
        String n = note == null || note.isBlank() ? null : note.trim().substring(0, Math.min(300, note.trim().length()));
        UUID id = jdbc.queryForObject("INSERT INTO audit_import_batches (tenant_id, kind, file_name, row_count, note, imported_by) VALUES (?,?,?,?,?,?) RETURNING id", UUID.class, t, kind, fileName.trim(), p.rows().size(), n, by);
        jdbc.batchUpdate("INSERT INTO audit_import_rows (batch_id, tenant_id, kind, row_no, entry_date, number, amount, entry_type, description, reference) VALUES (?,?,?,?,?,?,?,?,?,?)",
                p.rows(), 500, (ps, r) -> {
                    ps.setObject(1, id); ps.setObject(2, t); ps.setString(3, kind); ps.setInt(4, r.rowNo()); ps.setObject(5, r.date()); ps.setString(6, r.number());
                    ps.setBigDecimal(7, r.amount()); ps.setString(8, r.type()); ps.setString(9, r.description()); ps.setString(10, r.reference());
                });
        trail.record(tenant, "AUDIT_DATA_IMPORTED", "AUDIT_IMPORT", id, null, Map.of("kind", kind, "file", fileName.trim(), "rows", p.rows().size()));
        return batches(tenant);
    }

    @Transactional
    public List<Batch> remove(TenantId tenant, UUID batchId) {
        UUID t = tenant.getValue();
        var rows = jdbc.queryForList("SELECT kind, file_name, row_count FROM audit_import_batches WHERE tenant_id = ? AND id = ?", t, batchId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("AuditImportBatch", batchId.toString());
        jdbc.update("DELETE FROM audit_import_batches WHERE id = ?", batchId);
        trail.record(tenant, "AUDIT_DATA_IMPORT_REMOVED", "AUDIT_IMPORT", batchId, Map.of("file", String.valueOf(rows.get(0).get("file_name")), "rows", String.valueOf(rows.get(0).get("row_count"))), null);
        return batches(tenant);
    }
}
