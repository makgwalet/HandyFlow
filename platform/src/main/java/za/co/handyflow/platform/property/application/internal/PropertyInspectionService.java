package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.InspectionPhotoIn;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.InspectionReportInput;
import za.co.handyflow.platform.property.domain.model.InspectionRules;
import za.co.handyflow.platform.property.domain.model.InspectionRules.Compared;
import za.co.handyflow.platform.property.domain.model.InspectionRules.Condition;
import za.co.handyflow.platform.property.domain.model.InspectionRules.Item;
import za.co.handyflow.platform.property.domain.model.PhotoPrep;
import za.co.handyflow.platform.property.domain.repository.PropPortalAccessGrantRepository;
import za.co.handyflow.platform.shared.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Inspection reports (items per room, photos, move-in comparison, signing) and photos on maintenance requests (PR-13). */
@Service
@RequiredArgsConstructor
public class PropertyInspectionService {

    public static final int MAX_ITEMS = 400, MAX_INSPECTION_PHOTOS = 60, MAX_MAINTENANCE_PHOTOS = 6;
    public static final int MAX_UPLOAD_BYTES = 10 * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final FileStorageService storage;
    private final TenantSequenceService sequences;
    private final PropPortalAccessGrantRepository grantRepo;

    public record ItemView(UUID id, String room, String item, String condition, String notes, BigDecimal estCost, String moveInCondition, boolean worse) {}
    public record PhotoView(UUID id, int number, String ref, UUID itemId, String room, String caption, boolean byTenant) {}
    public record ReportView(UUID id, UUID unitId, UUID leaseId, String type, String status, String number, LocalDateTime inspectedAt, String inspectedBy, String lessee,
                             Boolean tenantPresent, String tenantRep, String agentName, String electricity, String water, Integer keysHanded, String notes, String moveInNumber,
                             List<ItemView> items, List<PhotoView> photos) {}
    public record ReportRow(UUID id, String type, String status, String number, LocalDateTime inspectedAt, String inspectedBy, String overall, int items, int photos) {}
    public record CreateReport(UUID leaseId, String type, LocalDateTime inspectedAt, String inspectedBy) {}
    public record ItemIn(UUID id, String room, String item, String condition, String notes, BigDecimal estCost) {}
    public record SaveReport(Boolean tenantPresent, String tenantRep, String agentName, String electricity, String water, Integer keysHanded, String notes, List<ItemIn> items) {}
    public record SignIn(boolean tenantPresent, String tenantName, String agentName) {}
    public record Media(byte[] bytes, String contentType) {}
    public record Finding(String report, String label, String condition, String notes, BigDecimal estCost, String photos) {}

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
    private static HandyFlowException conflict(String m, String code) { return new HandyFlowException(m, HttpStatus.CONFLICT, code); }
    private static String clean(String s, int max) { if (s == null) return null; String t = s.trim(); return t.isEmpty() ? null : (t.length() > max ? t.substring(0, max) : t); }

    // ── Reports ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ReportRow> list(TenantId t, UUID unitId) {
        return jdbc.query("""
                SELECT i.id, i.type, i.status, i.number, i.inspected_at, i.inspected_by, i.overall_condition,
                       (SELECT count(*) FROM property_inspection_items x WHERE x.inspection_id = i.id),
                       (SELECT count(*) FROM property_media m WHERE m.subject_type = 'INSPECTION' AND m.subject_id = i.id)
                  FROM property_inspections i WHERE i.tenant_id = ? AND i.unit_id = ? ORDER BY i.inspected_at DESC LIMIT 200""",
                (rs, n) -> new ReportRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toLocalDateTime(), rs.getString(6), rs.getString(7), rs.getInt(8), rs.getInt(9)),
                t.getValue(), unitId);
    }

    /** What got worse on the lease's latest signed move-out report, ready to quote as evidence for a deposit deduction. Empty when there is none. */
    @Transactional(readOnly = true)
    public List<Finding> findings(TenantId t, UUID leaseId) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT id, unit_id FROM property_inspections WHERE tenant_id = ? AND lease_id = ? AND type = 'MOVE_OUT' AND status = 'SIGNED' ORDER BY inspected_at DESC LIMIT 1", t.getValue(), leaseId);
        if (l.isEmpty()) return List.of();
        ReportView r = get(t, (UUID) l.get(0).get("unit_id"), (UUID) l.get(0).get("id"));
        boolean compare = r.moveInNumber() != null;
        List<Finding> out = new ArrayList<>();
        for (ItemView i : r.items()) {
            boolean counts = compare ? i.worse() : (i.condition().equals("POOR") || i.condition().equals("DAMAGED"));
            if (!counts) continue;
            String refs = String.join(", ", r.photos().stream().filter(p -> i.id().equals(p.itemId())).map(PhotoView::ref).toList());
            out.add(new Finding(r.number(), i.room() + " · " + i.item(), i.condition(), i.notes(), i.estCost(), refs));
        }
        return out;
    }

    @Transactional
    public UUID create(TenantId t, UUID unitId, CreateReport r) {
        Integer unit = jdbc.queryForObject("SELECT count(*) FROM property_units WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, unitId, t.getValue());
        if (unit == null || unit == 0) throw new ResourceNotFoundException("Unit", unitId.toString());
        String type = r.type() == null ? "" : r.type().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("MOVE_IN", "MOVE_OUT", "ROUTINE", "MAINTENANCE").contains(type)) throw bad("Type must be MOVE_IN, MOVE_OUT, ROUTINE or MAINTENANCE.", "TYPE");
        if (r.inspectedAt() == null) throw bad("Give the date and time of the inspection.", "DATE");
        if (r.inspectedAt().isAfter(LocalDateTime.now().plusDays(1))) throw bad("The inspection cannot be in the future.", "DATE");
        if (r.leaseId() != null) {
            Integer l = jdbc.queryForObject("SELECT count(*) FROM leases WHERE id = ? AND tenant_id = ? AND unit_id = ?", Integer.class, r.leaseId(), t.getValue(), unitId);
            if (l == null || l == 0) throw bad("That lease is not a lease of this unit.", "LEASE");
        } else if (type.equals("MOVE_IN") || type.equals("MOVE_OUT")) throw bad("A move-in or move-out report belongs to a lease. Choose the lease.", "LEASE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO property_inspections (id, tenant_id, unit_id, lease_id, type, inspected_at, inspected_by, overall_condition, status) VALUES (?,?,?,?,?,?,?,'GOOD','DRAFT')",
                id, t.getValue(), unitId, r.leaseId(), type, Timestamp.valueOf(r.inspectedAt()), clean(r.inspectedBy(), 100));
        return id;
    }

    private Map<String, Object> raw(TenantId t, UUID unitId, UUID id) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT * FROM property_inspections WHERE id = ? AND tenant_id = ? AND unit_id = ?", id, t.getValue(), unitId);
        if (l.isEmpty()) throw new ResourceNotFoundException("Inspection", id.toString());
        return l.get(0);
    }

    private void needDraft(Map<String, Object> r) {
        if (!InspectionRules.editable((String) r.get("status"))) throw conflict("This report is " + ("SIGNED".equals(r.get("status")) ? "signed" : "an old-style record") + " and cannot be changed.", "LOCKED");
    }

    /** The latest signed move-in report of the same lease, for a move-out report; null otherwise. */
    private Map<String, Object> moveInOf(TenantId t, Map<String, Object> r) {
        if (!"MOVE_OUT".equals(r.get("type")) || r.get("lease_id") == null) return null;
        List<Map<String, Object>> l = jdbc.queryForList("SELECT id, number FROM property_inspections WHERE tenant_id = ? AND lease_id = ? AND type = 'MOVE_IN' AND status = 'SIGNED' ORDER BY inspected_at DESC LIMIT 1", t.getValue(), r.get("lease_id"));
        return l.isEmpty() ? null : l.get(0);
    }

    private List<Item> itemsOf(UUID inspectionId) {
        return jdbc.query("SELECT room, item, condition, notes, est_cost FROM property_inspection_items WHERE inspection_id = ? ORDER BY sort_order",
                (rs, n) -> new Item(rs.getString(1), rs.getString(2), Condition.valueOf(rs.getString(3)), rs.getString(4), rs.getBigDecimal(5)), inspectionId);
    }

    @Transactional(readOnly = true)
    public ReportView get(TenantId t, UUID unitId, UUID id) {
        Map<String, Object> r = raw(t, unitId, id);
        Map<String, Object> mi = moveInOf(t, r);
        Map<String, Condition> before = new HashMap<>();
        if (mi != null) for (Item i : itemsOf((UUID) mi.get("id"))) before.put(InspectionRules.itemKey(i.room(), i.item()), i.condition());
        List<ItemView> items = jdbc.query("SELECT id, room, item, condition, notes, est_cost FROM property_inspection_items WHERE inspection_id = ? ORDER BY sort_order", (rs, n) -> {
            Condition c = Condition.valueOf(rs.getString(4)); Condition b = before.get(InspectionRules.itemKey(rs.getString(2), rs.getString(3)));
            return new ItemView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), c.name(), rs.getString(5), rs.getBigDecimal(6), b == null ? null : b.name(), b != null && b.rank >= 0 && c.rank > b.rank);
        }, id);
        String lessee = r.get("lease_id") == null ? null : jdbc.queryForObject("SELECT lessee_name FROM leases WHERE id = ?", String.class, r.get("lease_id"));
        return new ReportView(id, unitId, (UUID) r.get("lease_id"), (String) r.get("type"), (String) r.get("status"), (String) r.get("number"), ((Timestamp) r.get("inspected_at")).toLocalDateTime(),
                (String) r.get("inspected_by"), lessee, (Boolean) r.get("tenant_present"), (String) r.get("tenant_rep"), (String) r.get("agent_name"), (String) r.get("electricity_reading"),
                (String) r.get("water_reading"), (Integer) r.get("keys_handed"), (String) r.get("notes"), mi == null ? null : (String) mi.get("number"), items, photos(t, "INSPECTION", id));
    }

    @Transactional
    public ReportView save(TenantId t, UUID unitId, UUID id, SaveReport b) {
        Map<String, Object> r = raw(t, unitId, id);
        needDraft(r);
        List<ItemIn> in = b.items() == null ? List.of() : b.items();
        if (in.size() > MAX_ITEMS) throw bad("A report can have up to " + MAX_ITEMS + " lines.", "ITEMS");
        for (ItemIn i : in) {
            if (clean(i.room(), 60) == null || clean(i.item(), 80) == null) throw bad("Every line needs a room and an item.", "ITEM");
            try { Condition.parse(i.condition()); } catch (IllegalArgumentException e) { throw bad(e.getMessage(), "CONDITION"); }
            if (i.estCost() != null && i.estCost().signum() < 0) throw bad("A cost cannot be negative.", "COST");
        }
        if (b.keysHanded() != null && (b.keysHanded() < 0 || b.keysHanded() > 99)) throw bad("Keys handed over: 0 to 99.", "KEYS");
        jdbc.update("""
                UPDATE property_inspections SET tenant_present = ?, tenant_rep = ?, agent_name = ?, electricity_reading = ?, water_reading = ?, keys_handed = ?, notes = ?, updated_at = now()
                 WHERE id = ?""", b.tenantPresent(), clean(b.tenantRep(), 100), clean(b.agentName(), 100), clean(b.electricity(), 30), clean(b.water(), 30), b.keysHanded(), b.notes(), id);
        Set<UUID> keep = new HashSet<>();
        int order = 0;
        for (ItemIn i : in) {
            order++;
            Condition c = Condition.parse(i.condition());
            int n = 0;
            if (i.id() != null) n = jdbc.update("UPDATE property_inspection_items SET sort_order = ?, room = ?, item = ?, condition = ?, notes = ?, est_cost = ? WHERE id = ? AND inspection_id = ?",
                    order, clean(i.room(), 60), clean(i.item(), 80), c.name(), clean(i.notes(), 500), i.estCost(), i.id(), id);
            if (n > 0) keep.add(i.id());
            else { UUID nid = UUID.randomUUID(); keep.add(nid);
                jdbc.update("INSERT INTO property_inspection_items (id, tenant_id, inspection_id, sort_order, room, item, condition, notes, est_cost) VALUES (?,?,?,?,?,?,?,?,?)",
                        nid, t.getValue(), id, order, clean(i.room(), 60), clean(i.item(), 80), c.name(), clean(i.notes(), 500), i.estCost()); }
        }
        for (UUID old : jdbc.queryForList("SELECT id FROM property_inspection_items WHERE inspection_id = ?", UUID.class, id))
            if (!keep.contains(old)) { jdbc.update("UPDATE property_media SET item_id = NULL WHERE item_id = ?", old); jdbc.update("DELETE FROM property_inspection_items WHERE id = ?", old); }
        return get(t, unitId, id);
    }

    @Transactional
    public ReportView sign(TenantId t, UUID unitId, UUID id, SignIn s, UUID user) {
        Map<String, Object> r = raw(t, unitId, id);
        needDraft(r);
        List<Item> items = itemsOf(id);
        if (items.isEmpty()) throw bad("Add at least one line before signing.", "EMPTY");
        if (clean(s.agentName(), 100) == null) throw bad("The person signing for the landlord must give their name.", "AGENT");
        if (s.tenantPresent() && clean(s.tenantName(), 100) == null) throw bad("Give the name of the tenant who signs.", "TENANT");
        int worst = items.stream().mapToInt(i -> i.condition().rank).max().orElse(0);
        String overall = worst <= 0 ? "GOOD" : worst == 1 ? "FAIR" : "POOR";
        String number = "IR-" + ((Timestamp) r.get("inspected_at")).toLocalDateTime().getYear() + "-" + String.format("%05d", sequences.nextValue(t, "property-inspection"));
        jdbc.update("""
                UPDATE property_inspections SET status = 'SIGNED', number = ?, signed_at = now(), signed_by = ?, tenant_present = ?, tenant_signed_name = ?, agent_signed_name = ?, overall_condition = ?, updated_at = now() WHERE id = ?""",
                number, user, s.tenantPresent(), s.tenantPresent() ? clean(s.tenantName(), 100) : null, clean(s.agentName(), 100), overall, id);
        return get(t, unitId, id);
    }

    @Transactional
    public void deleteDraft(TenantId t, UUID unitId, UUID id) {
        needDraft(raw(t, unitId, id));
        for (String key : jdbc.queryForList("SELECT storage_key FROM property_media WHERE subject_type = 'INSPECTION' AND subject_id = ?", String.class, id)) dropFile(key);
        jdbc.update("DELETE FROM property_media WHERE subject_type = 'INSPECTION' AND subject_id = ?", id);
        jdbc.update("DELETE FROM property_inspections WHERE id = ?", id);
    }

    // ── PDF input ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public InspectionReportInput pdfInput(TenantId t, UUID unitId, UUID id) {
        Map<String, Object> r = raw(t, unitId, id);
        Map<String, Object> mi = moveInOf(t, r);
        List<Item> now = itemsOf(id);
        List<Item> before = mi == null ? List.of() : itemsOf((UUID) mi.get("id"));
        List<Compared> rows = InspectionRules.compare(before, now);
        List<Map<String, Object>> media = jdbc.queryForList("""
                SELECT m.id, m.ref_no, m.room, m.caption, m.storage_key, i.room AS i_room, i.item AS i_item
                  FROM property_media m LEFT JOIN property_inspection_items i ON i.id = m.item_id
                 WHERE m.subject_type = 'INSPECTION' AND m.subject_id = ? ORDER BY m.ref_no""", id);
        Map<String, List<Integer>> byItem = new HashMap<>();
        List<InspectionPhotoIn> photos = new ArrayList<>();
        for (Map<String, Object> m : media) {
            int no = (Integer) m.get("ref_no");
            String uri;
            try { uri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(storage.retrieve((String) m.get("storage_key"))); }
            catch (IOException e) { uri = null; }
            if (uri == null) continue;                                    // a missing file is left out rather than breaking the report
            photos.add(new InspectionPhotoIn(no, (String) m.get("room"), (String) m.get("caption"), uri));
            if (m.get("i_item") != null) byItem.computeIfAbsent(InspectionRules.itemKey((String) m.get("i_room"), (String) m.get("i_item")), k -> new ArrayList<>()).add(no);
        }
        String unit = jdbc.queryForObject("SELECT 'Unit ' || unit_number FROM property_units WHERE id = ?", String.class, unitId);
        String lessee = r.get("lease_id") == null ? null : jdbc.queryForObject("SELECT lessee_name FROM leases WHERE id = ?", String.class, r.get("lease_id"));
        LocalDate date = ((Timestamp) r.get("inspected_at")).toLocalDateTime().toLocalDate();
        Timestamp signed = (Timestamp) r.get("signed_at");
        return new InspectionReportInput((String) r.get("number"), (String) r.get("type"), date, unit, lessee, "SIGNED".equals(r.get("status")), (Boolean) r.get("tenant_present"), (String) r.get("tenant_rep"),
                (String) r.get("agent_name") != null ? (String) r.get("agent_name") : (String) r.get("inspected_by"), (String) r.get("electricity_reading"), (String) r.get("water_reading"), (Integer) r.get("keys_handed"),
                mi == null ? null : (String) mi.get("number"), rows, byItem, photos, (String) r.get("tenant_signed_name"), (String) r.get("agent_signed_name"), signed == null ? null : signed.toInstant());
    }

    // ── Photos ────────────────────────────────────────────────────────────────

    private List<PhotoView> photos(TenantId t, String type, UUID subject) {
        return jdbc.query("SELECT id, ref_no, item_id, room, caption, uploaded_by_portal FROM property_media WHERE tenant_id = ? AND subject_type = ? AND subject_id = ? ORDER BY ref_no",
                (rs, n) -> new PhotoView(rs.getObject(1, UUID.class), rs.getInt(2), InspectionRules.photoRef(rs.getInt(2)), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getBoolean(6)), t.getValue(), type, subject);
    }

    @Transactional(readOnly = true)
    public List<PhotoView> inspectionPhotos(TenantId t, UUID unitId, UUID inspectionId) { raw(t, unitId, inspectionId); return photos(t, "INSPECTION", inspectionId); }

    @Transactional
    public PhotoView addInspectionPhoto(TenantId t, UUID unitId, UUID inspectionId, UUID itemId, String room, String caption, String filename, byte[] bytes, UUID user) {
        needDraft(raw(t, unitId, inspectionId));
        if (itemId != null) {
            Integer ok = jdbc.queryForObject("SELECT count(*) FROM property_inspection_items WHERE id = ? AND inspection_id = ?", Integer.class, itemId, inspectionId);
            if (ok == null || ok == 0) throw bad("That line is not on this report.", "ITEM");
        }
        return addMedia(t, "INSPECTION", inspectionId, itemId, room, caption, filename, bytes, user, false, MAX_INSPECTION_PHOTOS);
    }

    @Transactional
    public PhotoView addMaintenancePhoto(TenantId t, UUID requestId, String caption, String filename, byte[] bytes, UUID user) {
        requireRequest(t, requestId);
        return addMedia(t, "MAINTENANCE", requestId, null, null, caption, filename, bytes, user, false, MAX_MAINTENANCE_PHOTOS);
    }

    /** A tenant adds a picture to their own open request. Checked against the lease they have been given access to. */
    @Transactional
    public PhotoView addPortalMaintenancePhoto(UUID portalUser, UUID leaseId, UUID requestId, String caption, String filename, byte[] bytes) {
        TenantId t = portalTenant(portalUser, leaseId);
        List<Map<String, Object>> q = jdbc.queryForList("SELECT status FROM maintenance_requests WHERE id = ? AND lease_id = ? AND tenant_id = ?", requestId, leaseId, t.getValue());
        if (q.isEmpty()) throw new ResourceNotFoundException("Maintenance request", requestId.toString());
        String st = (String) q.get(0).get("status");
        if (!st.equals("OPEN") && !st.equals("IN_PROGRESS")) throw conflict("This request is closed, so pictures cannot be added.", "CLOSED");
        return addMedia(t, "MAINTENANCE", requestId, null, null, caption, filename, bytes, portalUser, true, MAX_MAINTENANCE_PHOTOS);
    }

    private TenantId portalTenant(UUID portalUser, UUID leaseId) {
        grantRepo.findActiveGrant(portalUser, leaseId).orElseThrow(() -> new HandyFlowException("You don't have access to this lease", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        List<Map<String, Object>> l = jdbc.queryForList("SELECT tenant_id, status FROM leases WHERE id = ? AND deleted_at IS NULL", leaseId);
        if (l.isEmpty()) throw new ResourceNotFoundException("Lease", leaseId.toString());
        if (!"ACTIVE".equals(l.get(0).get("status"))) throw new HandyFlowException("This lease has ended, so it can be viewed but not changed.", HttpStatus.FORBIDDEN, "LEASE_ENDED");
        return TenantId.of((UUID) l.get(0).get("tenant_id"));
    }

    private void requireRequest(TenantId t, UUID requestId) {
        Integer ok = jdbc.queryForObject("SELECT count(*) FROM maintenance_requests WHERE id = ? AND tenant_id = ?", Integer.class, requestId, t.getValue());
        if (ok == null || ok == 0) throw new ResourceNotFoundException("Maintenance request", requestId.toString());
    }

    private PhotoView addMedia(TenantId t, String type, UUID subject, UUID itemId, String room, String caption, String filename, byte[] bytes, UUID user, boolean portal, int max) {
        if (bytes == null || bytes.length == 0) throw bad("Choose a picture to upload.", "EMPTY");
        if (bytes.length > MAX_UPLOAD_BYTES) throw bad("That picture is too big (over 10 MB).", "TOO_BIG");
        String problem = FileSignatureRules.problem(filename == null ? "" : filename, Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES)), Set.of(FileSignatureRules.Detected.PNG, FileSignatureRules.Detected.JPEG));
        if (problem != null) throw bad(problem, "FILE");
        Integer count = jdbc.queryForObject("SELECT count(*) FROM property_media WHERE subject_type = ? AND subject_id = ?", Integer.class, type, subject);
        if (count != null && count >= max) throw bad("Up to " + max + " pictures can be added here.", "LIMIT");
        PhotoPrep.Result img;
        try { img = PhotoPrep.prepare(bytes); } catch (PhotoPrep.BadImage e) { throw bad(e.getMessage(), "IMAGE"); }
        String key;
        try { key = storage.store("property/" + t.getValue() + "/" + type.toLowerCase(Locale.ROOT) + "/" + subject, "photo.jpg", "image/jpeg", img.jpeg()); }
        catch (IOException e) { throw new HandyFlowException("The picture could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "STORE"); }
        UUID id = UUID.randomUUID();
        try {
            Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(ref_no), 0) + 1 FROM property_media WHERE subject_type = ? AND subject_id = ?", Integer.class, type, subject);
            jdbc.update("INSERT INTO property_media (id, tenant_id, subject_type, subject_id, item_id, room, caption, ref_no, storage_key, content_type, size_bytes, uploaded_by, uploaded_by_portal) VALUES (?,?,?,?,?,?,?,?,?,'image/jpeg',?,?,?)",
                    id, t.getValue(), type, subject, itemId, clean(room, 60), clean(caption, 200), next, key, img.jpeg().length, user, portal);
            return new PhotoView(id, next, InspectionRules.photoRef(next), itemId, clean(room, 60), clean(caption, 200), portal);
        } catch (DuplicateKeyException e) {
            dropFile(key);
            throw conflict("Another picture was added at the same moment. Try again.", "RACE");
        }
    }

    @Transactional(readOnly = true)
    public List<PhotoView> maintenancePhotos(TenantId t, UUID requestId) { requireRequest(t, requestId); return photos(t, "MAINTENANCE", requestId); }

    @Transactional(readOnly = true)
    public List<PhotoView> portalMaintenancePhotos(UUID portalUser, UUID leaseId, UUID requestId) {
        grantRepo.findActiveGrant(portalUser, leaseId).orElseThrow(() -> new HandyFlowException("You don't have access to this lease", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        List<Map<String, Object>> q = jdbc.queryForList("SELECT tenant_id FROM maintenance_requests WHERE id = ? AND lease_id = ?", requestId, leaseId);
        if (q.isEmpty()) throw new ResourceNotFoundException("Maintenance request", requestId.toString());
        return photos(TenantId.of((UUID) q.get(0).get("tenant_id")), "MAINTENANCE", requestId);
    }

    /** Bytes of one picture. The subject says where it must belong, so a photo id from another report or tenant gives nothing. */
    @Transactional(readOnly = true)
    public Media media(TenantId t, String type, UUID subject, UUID photoId) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT storage_key, content_type FROM property_media WHERE id = ? AND tenant_id = ? AND subject_type = ? AND subject_id = ?", photoId, t.getValue(), type, subject);
        if (l.isEmpty()) throw new ResourceNotFoundException("Photo", photoId.toString());
        try { return new Media(storage.retrieve((String) l.get(0).get("storage_key")), (String) l.get(0).get("content_type")); }
        catch (IOException e) { throw new ResourceNotFoundException("Photo", photoId.toString()); }
    }

    @Transactional(readOnly = true)
    public Media portalMedia(UUID portalUser, UUID leaseId, UUID requestId, UUID photoId) {
        List<PhotoView> all = portalMaintenancePhotos(portalUser, leaseId, requestId);
        if (all.stream().noneMatch(p -> p.id().equals(photoId))) throw new ResourceNotFoundException("Photo", photoId.toString());
        UUID tenant = jdbc.queryForObject("SELECT tenant_id FROM maintenance_requests WHERE id = ?", UUID.class, requestId);
        return media(TenantId.of(tenant), "MAINTENANCE", requestId, photoId);
    }

    @Transactional
    public void deleteInspectionPhoto(TenantId t, UUID unitId, UUID inspectionId, UUID photoId) {
        needDraft(raw(t, unitId, inspectionId));
        deleteMedia(t, "INSPECTION", inspectionId, photoId);
    }

    @Transactional
    public void deleteMaintenancePhoto(TenantId t, UUID requestId, UUID photoId) { requireRequest(t, requestId); deleteMedia(t, "MAINTENANCE", requestId, photoId); }

    private void deleteMedia(TenantId t, String type, UUID subject, UUID photoId) {
        List<String> keys = jdbc.queryForList("SELECT storage_key FROM property_media WHERE id = ? AND tenant_id = ? AND subject_type = ? AND subject_id = ?", String.class, photoId, t.getValue(), type, subject);
        if (keys.isEmpty()) throw new ResourceNotFoundException("Photo", photoId.toString());
        jdbc.update("DELETE FROM property_media WHERE id = ?", photoId);
        dropFile(keys.get(0));
    }

    private void dropFile(String key) { try { storage.delete(key); } catch (IOException ignored) { /* the row is gone; a leftover file is harmless and deletes are idempotent */ } }
}
