package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.insurance.domain.model.CertificateRules;
import za.co.handyflow.platform.insurance.dto.InsCertificateDtos.*;
import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Certificates of insurance held for contractors and suppliers: who is covered for what, until when, and the certificate itself.
 * Tenant-scoped. The register is not tied to one type of cover, so a person limited to some types of cover does not see it.
 */
@Service
@RequiredArgsConstructor
public class InsCertificateService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;
    private final FileStorageService storage;
    private final InsAccess access;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_CERTIFICATE_INVALID"); }
    private static LocalDate today() { return LocalDate.now(SAST); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static final String SELECT = "SELECT id, contractor_name, contact, cert_type, insurer_name, policy_number, cover_amount, valid_from, expiry_date, notes, link_type, link_label, file_name, size_bytes, updated_at FROM ins_certificates ";

    private CertificateResponse map(java.sql.ResultSet rs, LocalDate today) throws java.sql.SQLException {
        LocalDate expiry = rs.getObject("expiry_date", LocalDate.class);
        String file = rs.getString("file_name");
        long size = rs.getLong("size_bytes");
        return new CertificateResponse(rs.getObject("id", UUID.class), rs.getString("contractor_name"), rs.getString("contact"), rs.getString("cert_type"), rs.getString("insurer_name"),
                rs.getString("policy_number"), rs.getBigDecimal("cover_amount"), rs.getObject("valid_from", LocalDate.class), expiry, rs.getString("notes"), rs.getString("link_type"), rs.getString("link_label"),
                CertificateRules.state(expiry, today), CertificateRules.daysLeft(expiry, today), file != null, file, file == null ? null : size, rs.getTimestamp("updated_at").toInstant());
    }

    @Transactional(readOnly = true)
    public List<CertificateResponse> list(TenantId t, String search, String state, String type) {
        access.requireWholeBook(t);
        LocalDate today = today();
        StringBuilder sql = new StringBuilder(SELECT + "WHERE tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t.getValue()));
        if (type != null && !type.isBlank()) { sql.append(" AND cert_type = ?"); args.add(type); }
        if (search != null && !search.isBlank()) {
            sql.append(" AND (lower(contractor_name) LIKE ? OR lower(coalesce(policy_number,'')) LIKE ? OR lower(coalesce(insurer_name,'')) LIKE ?)");
            String like = "%" + search.trim().toLowerCase().replace("%", "").replace("_", "") + "%";
            args.add(like); args.add(like); args.add(like);
        }
        sql.append(" ORDER BY expiry_date ASC, contractor_name ASC LIMIT 1000");
        List<CertificateResponse> rows = jdbc.query(sql.toString(), (rs, n) -> map(rs, today), args.toArray());
        if (state == null || state.isBlank()) return rows;
        if (!List.of(CertificateRules.VALID, CertificateRules.EXPIRING, CertificateRules.EXPIRED).contains(state)) throw bad("State must be VALID, EXPIRING or EXPIRED");
        return rows.stream().filter(r -> state.equals(r.state())).toList();
    }

    @Transactional(readOnly = true)
    public Totals totals(TenantId t) {
        access.requireWholeBook(t);
        LocalDate today = today();
        long[] c = new long[4];
        jdbc.query("SELECT expiry_date, file_name FROM ins_certificates WHERE tenant_id = ?", rs -> {
            String st = CertificateRules.state(rs.getObject(1, LocalDate.class), today);
            c[CertificateRules.VALID.equals(st) ? 0 : CertificateRules.EXPIRING.equals(st) ? 1 : 2]++;
            if (rs.getString(2) == null) c[3]++;
        }, t.getValue());
        return new Totals(c[0], c[1], c[2], c[3]);
    }

    private CertificateResponse load(TenantId t, UUID id) {
        access.requireWholeBook(t);
        LocalDate today = today();
        CertificateResponse r = jdbc.query(SELECT + "WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? map(rs, today) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsCertificate", id.toString());
        return r;
    }

    private void check(CertificateRequest r) {
        String problem = CertificateRules.problem(r.contractorName(), r.certType(), r.coverAmount(), r.validFrom(), r.expiryDate());
        if (problem == null) problem = CertificateRules.linkProblem(r.linkType(), r.linkLabel());
        if (problem != null) throw bad(problem);
    }

    private static String linkType(CertificateRequest r) { return blank(r.linkLabel()) == null ? null : r.linkType(); }

    @Transactional
    public CertificateResponse create(TenantId t, CertificateRequest r) {
        access.requireWholeBook(t);
        check(r);
        UUID id = UUID.randomUUID();
        UUID actor = null; String name = null;
        try { actor = TenantContext.getCurrentUserId(); name = TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* system */ }
        jdbc.update("INSERT INTO ins_certificates (id, tenant_id, contractor_name, contact, cert_type, insurer_name, policy_number, cover_amount, valid_from, expiry_date, notes, link_type, link_label, created_by, created_name) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), r.contractorName().trim(), blank(r.contact()), r.certType(), blank(r.insurerName()), blank(r.policyNumber()), r.coverAmount(), r.validFrom(), r.expiryDate(), blank(r.notes()), linkType(r), blank(r.linkLabel()), actor, name);
        return load(t, id);
    }

    @Transactional
    public CertificateResponse update(TenantId t, UUID id, CertificateRequest r) {
        CertificateResponse before = load(t, id);
        check(r);
        Integer stage = jdbc.query("SELECT reminder_stage FROM ins_certificates WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? (Integer) rs.getObject(1) : null, t.getValue(), id);
        jdbc.update("UPDATE ins_certificates SET contractor_name = ?, contact = ?, cert_type = ?, insurer_name = ?, policy_number = ?, cover_amount = ?, valid_from = ?, expiry_date = ?, notes = ?, link_type = ?, link_label = ?, reminder_stage = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                r.contractorName().trim(), blank(r.contact()), r.certType(), blank(r.insurerName()), blank(r.policyNumber()), r.coverAmount(), r.validFrom(), r.expiryDate(), blank(r.notes()), linkType(r), blank(r.linkLabel()),
                CertificateRules.stageAfterSave(before.expiryDate(), r.expiryDate(), stage), t.getValue(), id);
        return load(t, id);
    }

    @Transactional
    public void delete(TenantId t, UUID id) {
        load(t, id);
        String key = jdbc.query("SELECT storage_key FROM ins_certificates WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? rs.getString(1) : null, t.getValue(), id);
        jdbc.update("DELETE FROM ins_certificates WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        if (key != null) { try { storage.delete(key); } catch (IOException ignored) { /* the record is gone; a stray stored file is harmless */ } }
    }

    /** Keeps one certificate file per row; a new upload replaces the old one. */
    @Transactional
    public CertificateResponse upload(TenantId t, UUID id, MultipartFile file) {
        load(t, id);
        if (file == null || file.isEmpty()) throw bad("Choose a file to upload");
        if (file.getSize() > InsPolicyDetailService.MAX_FILE_BYTES) throw bad("The file is larger than 15 MB");
        String name = InsPolicyDetailService.safeName(file.getOriginalFilename());
        byte[] bytes;
        try { bytes = file.getBytes(); } catch (IOException e) { throw bad("The file could not be read"); }
        String problem = FileSignatureRules.problem(name, Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES)), FileSignatureRules.DOCUMENT_TYPES);
        if (problem != null) throw bad(problem);
        String key;
        try { key = storage.store("insurance/" + t.getValue() + "/certificates/" + id, name, file.getContentType(), bytes); }
        catch (IOException e) { throw new HandyFlowException("The file could not be stored. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_STORE_FAILED"); }
        String old = jdbc.query("SELECT storage_key FROM ins_certificates WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? rs.getString(1) : null, t.getValue(), id);
        jdbc.update("UPDATE ins_certificates SET file_name = ?, content_type = ?, size_bytes = ?, storage_key = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                name, file.getContentType(), (long) bytes.length, key, t.getValue(), id);
        if (old != null) { try { storage.delete(old); } catch (IOException ignored) { /* harmless */ } }
        return load(t, id);
    }

    @Transactional(readOnly = true)
    public InsPolicyDetailService.Download download(TenantId t, UUID id) {
        load(t, id);
        record Row(String name, String type, String key) {}
        Row r = jdbc.query("SELECT file_name, content_type, storage_key FROM ins_certificates WHERE tenant_id = ? AND id = ? AND storage_key IS NOT NULL",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2), rs.getString(3)) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsCertificateFile", id.toString());
        try { return new InsPolicyDetailService.Download(r.name(), r.type(), storage.retrieve(r.key())); }
        catch (IOException e) { throw new HandyFlowException("The file could not be read from storage", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_READ_FAILED"); }
    }
}
