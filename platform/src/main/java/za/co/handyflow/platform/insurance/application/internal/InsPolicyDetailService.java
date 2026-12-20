package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.*;
import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InsurableAssetSource;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** A policy's schedule of items, contacts and documents, plus the cover overview. Every query is tenant-scoped. */
@Service
@RequiredArgsConstructor
public class InsPolicyDetailService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    public static final long MAX_FILE_BYTES = 15L * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final InsPolicyRepository policies;
    private final InsPolicyAudit audit;
    private final FileStorageService storage;
    private final InsCoverService cover;
    private final InsAccess access;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_INVALID"); }

    private InsPolicy own(TenantId t, UUID id) {
        InsPolicy found = policies.findActiveById(t, id).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", id.toString()));
        access.requireLine(t, found.getLineOfBusiness());
        access.requirePolicyEntity(t, found.getId());
        return found;
    }

    /** Items and contacts describe cover that is, or will be, in force; finished policies are read-only. */
    private InsPolicy ownOpen(TenantId t, UUID id) {
        InsPolicy p = own(t, id);
        if (!"SCHEDULED".equals(p.getStatus()) && !p.isRenewable()) {
            throw new HandyFlowException("Policy " + p.getPolicyNumber() + " is " + p.getStatus() + " and can no longer be changed", HttpStatus.CONFLICT, "INSURANCE_CLOSED");
        }
        return p;
    }

    // ── items ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ItemResponse> items(TenantId t, UUID policyId) {
        own(t, policyId);
        return jdbc.query("SELECT id, description, asset_type, asset_reference, sum_insured, notes, asset_source, asset_id, asset_name FROM ins_policy_items WHERE tenant_id = ? AND policy_id = ? ORDER BY created_at, id",
                (rs, i) -> new ItemResponse(rs.getObject("id", UUID.class), rs.getString("description"), rs.getString("asset_type"), rs.getString("asset_reference"),
                        rs.getBigDecimal("sum_insured"), rs.getString("notes"), rs.getString("asset_source"), rs.getObject("asset_id", UUID.class), rs.getString("asset_name")), t.getValue(), policyId);
    }

    /** Checks the item and, when it is linked to an asset, looks that asset up (so the name can be kept as a snapshot). */
    private InsurableAssetSource.Asset checkItem(TenantId t, UUID policyId, UUID itemId, ItemRequest r) {
        if ((r.assetSource() == null || r.assetSource().isBlank()) != (r.assetId() == null)) throw bad("An asset link needs both the module and the asset");
        InsurableAssetSource.Asset linked = null;
        if (r.assetId() != null) {
            linked = cover.resolve(t, r.assetSource(), r.assetId());
            Long same = jdbc.queryForObject("SELECT count(*) FROM ins_policy_items WHERE tenant_id = ? AND policy_id = ? AND asset_source = ? AND asset_id = ? AND id <> ?",
                    Long.class, t.getValue(), policyId, r.assetSource(), r.assetId(), itemId == null ? new UUID(0L, 0L) : itemId);
            if (same != null && same > 0) throw new HandyFlowException(linked.name() + " is already listed on this policy", HttpStatus.CONFLICT, "INSURANCE_ASSET_DUPLICATE");
        }
        if (r.assetType() != null && !r.assetType().isBlank() && !InsuranceRules.ASSET_TYPES.contains(r.assetType())) throw bad("Asset type must be one of " + String.join(", ", InsuranceRules.ASSET_TYPES));
        if (r.sumInsured() != null && r.sumInsured().signum() < 0) throw bad("The sum insured cannot be negative");
        return linked;
    }

    @Transactional
    public ItemResponse addItem(TenantId t, UUID policyId, ItemRequest r) {
        InsPolicy p = ownOpen(t, policyId);
        InsurableAssetSource.Asset linked = checkItem(t, policyId, null, r);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ins_policy_items (id, tenant_id, policy_id, description, asset_type, asset_reference, sum_insured, notes, asset_source, asset_id, asset_name) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), policyId, r.description().trim(), blank(r.assetType()), blank(r.assetReference()), r.sumInsured(), blank(r.notes()),
                linked == null ? null : r.assetSource(), linked == null ? null : linked.id(), linked == null ? null : linked.name());
        audit.record(p, "ITEM_ADDED", "Item added: " + r.description().trim() + (linked == null ? "" : " (linked to " + linked.name() + ")"), null, r.sumInsured() == null ? null : r.sumInsured().toPlainString());
        return new ItemResponse(id, r.description().trim(), blank(r.assetType()), blank(r.assetReference()), r.sumInsured(), blank(r.notes()),
                linked == null ? null : r.assetSource(), linked == null ? null : linked.id(), linked == null ? null : linked.name());
    }

    @Transactional
    public ItemResponse updateItem(TenantId t, UUID policyId, UUID itemId, ItemRequest r) {
        InsPolicy p = ownOpen(t, policyId);
        InsurableAssetSource.Asset linked = checkItem(t, policyId, itemId, r);
        BigDecimal before = jdbc.query("SELECT sum_insured FROM ins_policy_items WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                rs -> rs.next() ? rs.getBigDecimal(1) : null, t.getValue(), policyId, itemId);
        int n = jdbc.update("UPDATE ins_policy_items SET description = ?, asset_type = ?, asset_reference = ?, sum_insured = ?, notes = ?, asset_source = ?, asset_id = ?, asset_name = ? WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                r.description().trim(), blank(r.assetType()), blank(r.assetReference()), r.sumInsured(), blank(r.notes()),
                linked == null ? null : r.assetSource(), linked == null ? null : linked.id(), linked == null ? null : linked.name(), t.getValue(), policyId, itemId);
        if (n == 0) throw new ResourceNotFoundException("InsPolicyItem", itemId.toString());
        boolean changed = before == null ? r.sumInsured() != null : r.sumInsured() == null || before.compareTo(r.sumInsured()) != 0;
        if (changed) {
            audit.record(p, "ITEM_CHANGED", "Item sum insured changed: " + r.description().trim(), before == null ? null : before.toPlainString(), r.sumInsured() == null ? null : r.sumInsured().toPlainString());
        }
        return new ItemResponse(itemId, r.description().trim(), blank(r.assetType()), blank(r.assetReference()), r.sumInsured(), blank(r.notes()),
                linked == null ? null : r.assetSource(), linked == null ? null : linked.id(), linked == null ? null : linked.name());
    }

    @Transactional
    public void deleteItem(TenantId t, UUID policyId, UUID itemId) {
        InsPolicy p = ownOpen(t, policyId);
        String d = jdbc.query("SELECT description FROM ins_policy_items WHERE tenant_id = ? AND policy_id = ? AND id = ?", rs -> rs.next() ? rs.getString(1) : null, t.getValue(), policyId, itemId);
        if (d == null) throw new ResourceNotFoundException("InsPolicyItem", itemId.toString());
        jdbc.update("DELETE FROM ins_policy_items WHERE tenant_id = ? AND policy_id = ? AND id = ?", t.getValue(), policyId, itemId);
        audit.record(p, "ITEM_REMOVED", "Item removed: " + d, null, null);
    }

    // ── contacts ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ContactResponse> contacts(TenantId t, UUID policyId) {
        own(t, policyId);
        return jdbc.query("SELECT id, role, name, phone, email FROM ins_policy_contacts WHERE tenant_id = ? AND policy_id = ? ORDER BY created_at, id",
                (rs, i) -> new ContactResponse(rs.getObject("id", UUID.class), rs.getString("role"), rs.getString("name"), rs.getString("phone"), rs.getString("email")), t.getValue(), policyId);
    }

    @Transactional
    public ContactResponse addContact(TenantId t, UUID policyId, ContactRequest r) {
        ownOpen(t, policyId);
        if (!InsuranceRules.CONTACT_ROLES.contains(r.role())) throw bad("Role must be one of " + String.join(", ", InsuranceRules.CONTACT_ROLES));
        if (r.email() != null && !r.email().isBlank() && !r.email().trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw bad("That email address does not look right");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ins_policy_contacts (id, tenant_id, policy_id, role, name, phone, email) VALUES (?,?,?,?,?,?,?)",
                id, t.getValue(), policyId, r.role(), r.name().trim(), blank(r.phone()), blank(r.email()));
        return new ContactResponse(id, r.role(), r.name().trim(), blank(r.phone()), blank(r.email()));
    }

    @Transactional
    public void deleteContact(TenantId t, UUID policyId, UUID contactId) {
        ownOpen(t, policyId);
        if (jdbc.update("DELETE FROM ins_policy_contacts WHERE tenant_id = ? AND policy_id = ? AND id = ?", t.getValue(), policyId, contactId) == 0) {
            throw new ResourceNotFoundException("InsPolicyContact", contactId.toString());
        }
    }

    // ── documents ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DocumentResponse> documents(TenantId t, UUID policyId) {
        own(t, policyId);
        return jdbc.query("SELECT id, doc_type, file_name, content_type, size_bytes, uploaded_name, uploaded_at FROM ins_policy_documents WHERE tenant_id = ? AND policy_id = ? ORDER BY uploaded_at DESC",
                (rs, i) -> new DocumentResponse(rs.getObject("id", UUID.class), rs.getString("doc_type"), rs.getString("file_name"), rs.getString("content_type"), rs.getLong("size_bytes"),
                        rs.getString("uploaded_name"), rs.getObject("uploaded_at", java.time.OffsetDateTime.class).toInstant()), t.getValue(), policyId);
    }

    /** Documents may be added to a policy in any status: a certificate or invoice often arrives after the term ends. */
    @Transactional
    public DocumentResponse upload(TenantId t, UUID policyId, String docType, MultipartFile file) {
        InsPolicy p = own(t, policyId);
        if (!InsuranceRules.DOC_TYPES.contains(docType)) throw bad("Document type must be one of " + String.join(", ", InsuranceRules.DOC_TYPES));
        if (file == null || file.isEmpty()) throw bad("Choose a file to upload");
        if (file.getSize() > MAX_FILE_BYTES) throw bad("The file is larger than 15 MB");
        String name = safeName(file.getOriginalFilename());
        byte[] bytes;
        try { bytes = file.getBytes(); } catch (IOException e) { throw bad("The file could not be read"); }
        String problem = FileSignatureRules.problem(name, Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES)), FileSignatureRules.DOCUMENT_TYPES);
        if (problem != null) throw bad(problem);
        String key;
        try { key = storage.store("insurance/" + t.getValue() + "/" + policyId, name, file.getContentType(), bytes); }
        catch (IOException e) { throw new HandyFlowException("The file could not be stored. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_STORE_FAILED"); }
        UUID id = UUID.randomUUID();
        UUID actor = null; String actorName = null;
        try { actor = TenantContext.getCurrentUserId(); actorName = TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no signed-in person */ }
        jdbc.update("INSERT INTO ins_policy_documents (id, tenant_id, policy_id, doc_type, file_name, content_type, size_bytes, storage_key, uploaded_by, uploaded_name) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), policyId, docType, name, file.getContentType(), bytes.length, key, actor, actorName);
        audit.record(p, "DOCUMENT_ADDED", "Document added: " + name, null, docType);
        return new DocumentResponse(id, docType, name, file.getContentType(), bytes.length, actorName, java.time.Instant.now());
    }

    public record Download(String fileName, String contentType, byte[] bytes) {}

    @Transactional(readOnly = true)
    public Download download(TenantId t, UUID policyId, UUID docId) {
        own(t, policyId);
        record Row(String name, String type, String key) {}
        Row r = jdbc.query("SELECT file_name, content_type, storage_key FROM ins_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2), rs.getString(3)) : null, t.getValue(), policyId, docId);
        if (r == null) throw new ResourceNotFoundException("InsPolicyDocument", docId.toString());
        try { return new Download(r.name(), r.type(), storage.retrieve(r.key())); }
        catch (IOException e) { throw new HandyFlowException("The file could not be read from storage", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_READ_FAILED"); }
    }

    @Transactional
    public void deleteDocument(TenantId t, UUID policyId, UUID docId) {
        InsPolicy p = own(t, policyId);
        record Row(String name, String key) {}
        Row r = jdbc.query("SELECT file_name, storage_key FROM ins_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2)) : null, t.getValue(), policyId, docId);
        if (r == null) throw new ResourceNotFoundException("InsPolicyDocument", docId.toString());
        jdbc.update("DELETE FROM ins_policy_documents WHERE tenant_id = ? AND policy_id = ? AND id = ?", t.getValue(), policyId, docId);
        audit.record(p, "DOCUMENT_REMOVED", "Document removed: " + r.name(), null, null);
        try { storage.delete(r.key()); } catch (IOException ignored) { /* the record is gone; a stray stored file is harmless */ }
    }

    // ── overview ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Overview overview(TenantId t) {
        access.requireWholeBook(t);
        LocalDate today = LocalDate.now(SAST);
        UUID tid = t.getValue();
        String year = "premium_amount * CASE premium_frequency WHEN 'MONTHLY' THEN 12 WHEN 'QUARTERLY' THEN 4 ELSE 1 END";
        List<LineSummary> byLine = jdbc.query(
                "SELECT line_of_business, count(*) c, COALESCE(sum(sum_insured),0) s, COALESCE(sum(" + year + "),0) y FROM ins_policies WHERE tenant_id = ? AND status IN ('ACTIVE','LAPSED') GROUP BY line_of_business ORDER BY y DESC",
                (rs, i) -> new LineSummary(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), tid);
        long later = jdbc.queryForObject("SELECT count(*) FROM ins_policies WHERE tenant_id = ? AND status = 'SCHEDULED'", Long.class, tid);
        long ended = jdbc.queryForObject("""
                SELECT count(*) FROM ins_policies p WHERE p.tenant_id = ? AND p.status = 'EXPIRED' AND p.expiry_date >= ?
                AND NOT EXISTS (SELECT 1 FROM ins_policies s WHERE s.renewal_of_policy_id = p.id AND s.status <> 'CANCELLED')
                """, Long.class, tid, java.sql.Date.valueOf(today.minusDays(60)));
        List<EndingSoon> soon = jdbc.query("""
                SELECT id, policy_number, insurer_name, line_of_business, asset_reference, expiry_date FROM ins_policies p
                WHERE p.tenant_id = ? AND p.status IN ('ACTIVE','LAPSED') AND p.expiry_date BETWEEN ? AND ?
                AND NOT EXISTS (SELECT 1 FROM ins_policies s WHERE s.renewal_of_policy_id = p.id AND s.status <> 'CANCELLED')
                ORDER BY p.expiry_date, p.policy_number
                """,
                (rs, i) -> {
                    LocalDate e = rs.getObject("expiry_date", LocalDate.class);
                    return new EndingSoon(rs.getObject("id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"), rs.getString("line_of_business"),
                            rs.getString("asset_reference"), e, java.time.temporal.ChronoUnit.DAYS.between(today, e));
                }, tid, java.sql.Date.valueOf(today), java.sql.Date.valueOf(today.plusDays(InsuranceRules.REMINDER_STAGES[0])));
        BigDecimal sum = byLine.stream().map(LineSummary::sumInsured).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal prem = byLine.stream().map(LineSummary::yearlyPremium).reduce(BigDecimal.ZERO, BigDecimal::add);
        long inForce = byLine.stream().mapToLong(LineSummary::policies).sum();
        InsDetailDtos.CoverGap gap = cover.gap(t);
        return new Overview(sum, prem, inForce, later, soon.size(), ended, byLine, soon, gap.total() - gap.excluded(), gap.uncovered() + gap.lapsed());
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    /** The file's display name without any folder part or odd characters. */
    static String safeName(String original) {
        String n = original == null ? "" : original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").trim();
        if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "document";
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }
}
