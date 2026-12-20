package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.insurance.domain.model.ClaimRules;
import za.co.handyflow.platform.insurance.domain.model.InsAccessRules;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.InsClaimDtos.*;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse;
import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InsurableAssetSource;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

/** Claims: report, work through the stages, keep the evidence, record the decision and the money. Every query is tenant-scoped. */
@Service
@RequiredArgsConstructor
public class InsClaimService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final String SELECT = """
            SELECT c.*, p.policy_number, p.insurer_name, p.line_of_business, p.start_date AS p_start, p.expiry_date AS p_expiry, p.excess_amount AS p_excess,
                   (SELECT string_agg(a.asset_name, ', ' ORDER BY a.asset_name) FROM ins_claim_assets a WHERE a.claim_id = c.id) AS asset_names
            FROM ins_claims c JOIN ins_policies p ON p.id = c.policy_id WHERE c.tenant_id = ?
            """;

    private final JdbcTemplate jdbc;
    private final InsPolicyRepository policies;
    private final InsCoverService cover;
    private final FileStorageService storage;
    private final InsAccess access;
    private final InsSettingsService settings;
    private final SeparationOfDutiesChecker separation;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_CLAIM_INVALID"); }
    private static LocalDate today() { return LocalDate.now(SAST); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void actor(UUID[] id, String[] name) {
        try { id[0] = TenantContext.getCurrentUserId(); name[0] = TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* system */ }
    }

    private void event(TenantId t, UUID claimId, String type, String from, String to, String summary) {
        UUID[] id = {null}; String[] name = {null};
        actor(id, name);
        jdbc.update("INSERT INTO ins_claim_events (id, tenant_id, claim_id, event_type, from_status, to_status, summary, actor_id, actor_name) VALUES (?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), claimId, type, from, to, cut(summary, 1000), id[0], name[0]);
    }
    private static String cut(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }

    // ── mapping ──────────────────────────────────────────────────────────────

    private static BigDecimal money(java.sql.ResultSet rs, String col) throws java.sql.SQLException { return rs.getBigDecimal(col); }
    private static LocalDate date(java.sql.ResultSet rs, String col) throws java.sql.SQLException { return rs.getObject(col, LocalDate.class); }

    private final RowMapper<ClaimSummary> summaryMapper = (rs, i) -> {
        String status = rs.getString("status");
        BigDecimal reserve = ClaimRules.reserve(status, money(rs, "estimated_loss"), money(rs, "submitted_amount"), money(rs, "approved_amount"));
        return new ClaimSummary(rs.getObject("id", UUID.class), rs.getString("claim_number"), status, rs.getString("incident_type"), date(rs, "incident_date"),
                rs.getObject("policy_id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"), rs.getString("insurer_reference"),
                money(rs, "estimated_loss"), money(rs, "submitted_amount"), reserve, ClaimRules.attention(status, date(rs, "notify_by"), date(rs, "next_action_on"), today()),
                rs.getString("asset_names"));
    };

    private ClaimResponse full(TenantId t, java.sql.ResultSet rs) throws java.sql.SQLException {
        String status = rs.getString("status");
        UUID id = rs.getObject("id", UUID.class);
        LocalDate incident = date(rs, "incident_date"), ps = date(rs, "p_start"), pe = date(rs, "p_expiry");
        List<ClaimAssetResponse> assets = jdbc.query("SELECT id, asset_source, asset_id, asset_name, description FROM ins_claim_assets WHERE tenant_id = ? AND claim_id = ? ORDER BY asset_name",
                (r, n) -> new ClaimAssetResponse(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, UUID.class), r.getString(4), r.getString(5)), t.getValue(), id);
        List<String> next = ClaimRules.next(status).stream().sorted(Comparator.comparingInt(ClaimRules.STATUSES::indexOf)).toList();
        return new ClaimResponse(id, rs.getString("claim_number"), status, next, rs.getString("incident_type"), incident, rs.getObject("incident_time", LocalTime.class),
                rs.getString("location"), rs.getString("description"), rs.getString("reporter_name"), money(rs, "estimated_loss"), date(rs, "notify_by"), date(rs, "next_action_on"),
                rs.getString("next_action_note"), ClaimRules.attention(status, date(rs, "notify_by"), date(rs, "next_action_on"), today()),
                rs.getObject("policy_id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"), rs.getString("line_of_business"), ps, pe,
                incident.isBefore(ps) || incident.isAfter(pe), money(rs, "p_excess"), rs.getString("insurer_reference"), date(rs, "submitted_on"), money(rs, "submitted_amount"),
                rs.getString("assessor_name"), rs.getString("assessor_contact"), date(rs, "decision_on"), rs.getString("decision_reason"), money(rs, "approved_amount"),
                money(rs, "excess_amount"), money(rs, "settlement_amount"), date(rs, "settled_on"), money(rs, "repair_cost"), money(rs, "recovery_amount"), date(rs, "closed_on"),
                rs.getString("closure_notes"), ClaimRules.reserve(status, money(rs, "estimated_loss"), money(rs, "submitted_amount"), money(rs, "approved_amount")),
                ClaimRules.detailsEditable(status), assets, rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private ClaimResponse load(TenantId t, UUID id, boolean lock) {
        ClaimResponse r = jdbc.query(SELECT + " AND c.id = ?" + (lock ? " FOR UPDATE OF c" : ""), rs -> rs.next() ? full(t, rs) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsClaim", id.toString());
        access.requireLine(t, r.lineOfBusiness());
        access.requirePolicyEntity(t, r.policyId());
        return r;
    }

    // ── create / read / update ───────────────────────────────────────────────

    @Transactional
    public ClaimResponse create(TenantId t, CreateClaimRequest r) {
        InsPolicy policy = policies.findActiveById(t, r.policyId()).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", r.policyId().toString()));
        access.requireCanUse(t, policy.getLineOfBusiness());
        access.requirePolicyEntity(t, policy.getId());
        if (!ClaimRules.TYPES.contains(r.incidentType())) throw bad("Type of incident must be one of " + String.join(", ", ClaimRules.TYPES));
        if (r.incidentDate().isAfter(today())) throw bad("The incident date cannot be in the future");
        if (r.estimatedLoss() != null && r.estimatedLoss().signum() < 0) throw bad("The estimated loss cannot be negative");
        if (r.notifyBy() != null && r.notifyBy().isBefore(r.incidentDate())) throw bad("The notify-by date cannot be before the incident");
        Integer seq = jdbc.queryForObject("""
                INSERT INTO ins_claim_counters (tenant_id, year, last_seq) VALUES (?, ?, 1)
                ON CONFLICT (tenant_id, year) DO UPDATE SET last_seq = ins_claim_counters.last_seq + 1 RETURNING last_seq
                """, Integer.class, t.getValue(), today().getYear());
        String number = String.format("CLM-%d-%04d", today().getYear(), seq);
        UUID id = UUID.randomUUID();
        UUID[] actorId = {null}; String[] actorName = {null};
        actor(actorId, actorName);
        String status = Boolean.TRUE.equals(r.draft()) ? "DRAFT" : "REPORTED";
        jdbc.update("""
                INSERT INTO ins_claims (id, tenant_id, claim_number, policy_id, status, incident_type, incident_date, incident_time, location, description,
                                        reporter_name, reporter_id, estimated_loss, notify_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, id, t.getValue(), number, policy.getId(), status, r.incidentType(), r.incidentDate(), r.incidentTime(), blank(r.location()), r.description().trim(),
                blank(r.reporterName()) != null ? r.reporterName().trim() : actorName[0], actorId[0], r.estimatedLoss(), r.notifyBy());
        for (ClaimAssetRequest a : r.assets() == null ? List.<ClaimAssetRequest>of() : r.assets()) addAssetRow(t, id, a);
        event(t, id, "CREATED", null, status, "Claim " + number + " opened as " + status + " on policy " + policy.getPolicyNumber());
        return load(t, id, false);
    }

    @Transactional(readOnly = true)
    public ClaimResponse get(TenantId t, UUID id) { return load(t, id, false); }

    /** status: null/"" = all, "open", "closed", or one status. */
    @Transactional(readOnly = true)
    public List<ClaimSummary> list(TenantId t, String status, UUID policyId, String search) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> args = new ArrayList<>(List.of(t.getValue()));
        if ("open".equals(status)) sql.append(" AND c.status NOT IN ('CLOSED','WITHDRAWN')");
        else if ("closed".equals(status)) sql.append(" AND c.status IN ('CLOSED','WITHDRAWN')");
        else if (status != null && !status.isBlank()) { sql.append(" AND c.status = ?"); args.add(status); }
        if (policyId != null) { sql.append(" AND c.policy_id = ?"); args.add(policyId); }
        InsAccess.Limit limit = access.limit(t, "p.line_of_business");
        sql.append(limit.sql()); args.addAll(limit.args());
        if (search != null && !search.isBlank()) {
            sql.append(" AND (LOWER(c.claim_number) LIKE ? OR LOWER(p.policy_number) LIKE ? OR LOWER(COALESCE(c.insurer_reference,'')) LIKE ? OR LOWER(c.description) LIKE ?)");
            String like = "%" + search.trim().toLowerCase().replace("%", "") + "%";
            for (int i = 0; i < 4; i++) args.add(like);
        }
        sql.append(" ORDER BY c.created_at DESC LIMIT 300");
        return jdbc.query(sql.toString(), summaryMapper, args.toArray());
    }

    @Transactional
    public ClaimResponse update(TenantId t, UUID id, UpdateClaimRequest r) {
        ClaimResponse c = load(t, id, true);
        if (!ClaimRules.isOpen(c.status())) throw new HandyFlowException("A " + c.status() + " claim cannot be changed. Reopen it first.", HttpStatus.CONFLICT, "INSURANCE_CLAIM_CLOSED");
        boolean touchesDetails = r.incidentType() != null || r.incidentDate() != null || r.incidentTime() != null || r.location() != null || r.description() != null
                || r.estimatedLoss() != null || r.notifyBy() != null;
        if (touchesDetails && !c.detailsEditable()) throw new HandyFlowException("The incident details cannot be changed once the claim has gone to the insurer. Add a note instead.", HttpStatus.CONFLICT, "INSURANCE_CLAIM_LOCKED");
        if (r.incidentType() != null && !ClaimRules.TYPES.contains(r.incidentType())) throw bad("Type of incident must be one of " + String.join(", ", ClaimRules.TYPES));
        if (r.incidentDate() != null && r.incidentDate().isAfter(today())) throw bad("The incident date cannot be in the future");
        for (BigDecimal v : new BigDecimal[]{r.estimatedLoss(), r.repairCost(), r.recoveryAmount()}) if (v != null && v.signum() < 0) throw bad("Amounts cannot be negative");
        jdbc.update("""
                UPDATE ins_claims SET incident_type = COALESCE(?, incident_type), incident_date = COALESCE(?, incident_date), incident_time = COALESCE(?, incident_time),
                    location = COALESCE(?, location), description = COALESCE(?, description), estimated_loss = COALESCE(?, estimated_loss), notify_by = COALESCE(?, notify_by),
                    assessor_name = COALESCE(?, assessor_name), assessor_contact = COALESCE(?, assessor_contact), repair_cost = COALESCE(?, repair_cost),
                    recovery_amount = COALESCE(?, recovery_amount), next_action_on = ?, next_action_note = ?, updated_at = now()
                WHERE tenant_id = ? AND id = ?
                """, r.incidentType(), r.incidentDate(), r.incidentTime(), blank(r.location()), blank(r.description()), r.estimatedLoss(), r.notifyBy(),
                blank(r.assessorName()), blank(r.assessorContact()), r.repairCost(), r.recoveryAmount(), r.nextActionOn(), blank(r.nextActionNote()), t.getValue(), id);
        event(t, id, "UPDATED", null, null, "Claim details updated");
        return load(t, id, false);
    }

    // ── stages ───────────────────────────────────────────────────────────────

    @Transactional
    public ClaimResponse transition(TenantId t, UUID id, TransitionRequest r) {
        ClaimResponse c = load(t, id, true);
        String to = r.to();
        ClaimRules.Step step = new ClaimRules.Step(blank(r.insurerReference()), r.submittedOn(), r.submittedAmount(), r.approvedAmount(), r.excessAmount(),
                r.settlementAmount(), r.settledOn(), blank(r.reason()), blank(r.note()));
        String problem = ClaimRules.problem(c.status(), to, step, new ClaimRules.Record(c.insurerReference(), c.submittedAmount(), c.approvedAmount()));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_CLAIM_STEP");
        Map<String, Object> set = new LinkedHashMap<>();
        if (blank(r.insurerReference()) != null) set.put("insurer_reference", r.insurerReference().trim());
        if (blank(r.assessorName()) != null) set.put("assessor_name", r.assessorName().trim());
        if (blank(r.assessorContact()) != null) set.put("assessor_contact", r.assessorContact().trim());
        if (r.repairCost() != null) set.put("repair_cost", r.repairCost());
        if (r.recoveryAmount() != null) set.put("recovery_amount", r.recoveryAmount());
        String text = blank(r.reason()) != null ? r.reason().trim() : blank(r.note());
        switch (to) {
            case "SUBMITTED" -> { set.put("submitted_on", r.submittedOn() != null ? r.submittedOn() : today()); set.put("submitted_amount", r.submittedAmount()); }
            case "APPROVED", "PARTIALLY_APPROVED" -> {
                set.put("decision_on", r.decisionOn() != null ? r.decisionOn() : today()); set.put("approved_amount", r.approvedAmount());
                set.put("excess_amount", r.excessAmount() != null ? r.excessAmount() : c.excessAmount() != null ? c.excessAmount() : c.policyExcess());
                if (text != null) set.put("decision_reason", text);
            }
            case "REJECTED" -> { set.put("decision_on", r.decisionOn() != null ? r.decisionOn() : today()); set.put("decision_reason", text); }
            case "SETTLED" -> {
                BigDecimal excess = r.excessAmount() != null ? r.excessAmount() : c.excessAmount();
                BigDecimal net = r.settlementAmount() != null ? r.settlementAmount() : ClaimRules.netSettlement(c.approvedAmount(), excess);
                requireSettlementApproval(t, c, net);
                set.put("excess_amount", excess);
                set.put("settlement_amount", net);
                set.put("settled_on", r.settledOn() != null ? r.settledOn() : today());
            }
            case "CLOSED" -> { set.put("closed_on", today()); set.put("closure_notes", text); }
            case "WITHDRAWN" -> { set.put("closed_on", today()); set.put("closure_notes", text); }
            case "REOPENED" -> set.put("closed_on", null);
            default -> { }
        }
        set.put("status", to);
        StringBuilder sql = new StringBuilder("UPDATE ins_claims SET ");
        List<Object> args = new ArrayList<>();
        for (Map.Entry<String, Object> e : set.entrySet()) { sql.append(e.getKey()).append(" = ?, "); args.add(e.getValue()); }
        sql.append("updated_at = now() WHERE tenant_id = ? AND id = ?");
        args.add(t.getValue()); args.add(id);
        jdbc.update(sql.toString(), args.toArray());
        event(t, id, "STATUS", c.status(), to, c.status() + " → " + to + (text == null ? "" : ": " + text));
        return load(t, id, false);
    }

    /**
     * When the business has switched on the settlement check (and the amount is above the threshold, if one is set), settling needs a
     * claims approver, and not the same person who recorded the insurer's decision. If nobody else could approve, the checker lets a
     * sole approver through and writes an audit event.
     */
    private void requireSettlementApproval(TenantId t, ClaimResponse c, BigDecimal net) {
        InsSettingsService.Settings s = settings.get(t);
        if (!InsAccessRules.settlementNeedsApproval(s.separateSettlement(), s.settlementApprovalOver(), net)) return;
        if (!access.has("INSURANCE_CLAIM_SETTLE_APPROVE", "INSURANCE_ADMIN")) {
            throw new HandyFlowException("Settling this claim needs a claims approver. Ask someone with that role to record the settlement.", HttpStatus.FORBIDDEN, "INSURANCE_APPROVAL_REQUIRED");
        }
        UUID earlier = jdbc.query("SELECT actor_id FROM ins_claim_events WHERE tenant_id = ? AND claim_id = ? AND event_type = 'STATUS' AND to_status IN ('APPROVED','PARTIALLY_APPROVED') ORDER BY created_at DESC LIMIT 1",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, t.getValue(), c.id());
        UUID actor = null;
        try { actor = TenantContext.getCurrentUserId(); } catch (RuntimeException ignored) { /* no signed-in person */ }
        separation.require(t, "INSURANCE_CLAIM_SETTLE_APPROVE", earlier, actor, "The person who recorded the insurer's decision cannot also settle this claim. Ask another approver.",
                "INSURANCE_CLAIM", c.id(), "settled claim " + c.claimNumber());
    }

    @Transactional
    public void addNote(TenantId t, UUID id, String text) {
        ClaimResponse c = load(t, id, false);
        event(t, id, "NOTE", c.status(), c.status(), text.trim());
        jdbc.update("UPDATE ins_claims SET updated_at = now() WHERE tenant_id = ? AND id = ?", t.getValue(), id);
    }

    @Transactional(readOnly = true)
    public List<ClaimEventResponse> events(TenantId t, UUID id) {
        load(t, id, false);
        return jdbc.query("SELECT id, event_type, from_status, to_status, summary, actor_name, created_at FROM ins_claim_events WHERE tenant_id = ? AND claim_id = ? ORDER BY created_at DESC, id",
                (rs, n) -> new ClaimEventResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getObject(7, OffsetDateTime.class).toInstant()), t.getValue(), id);
    }

    // ── affected assets ──────────────────────────────────────────────────────

    private void addAssetRow(TenantId t, UUID claimId, ClaimAssetRequest a) {
        if ((a.assetSource() == null || a.assetSource().isBlank()) != (a.assetId() == null)) throw bad("An asset link needs both the module and the asset");
        String name = blank(a.assetName());
        String source = null; UUID assetId = null;
        if (a.assetId() != null) {
            InsurableAssetSource.Asset found = cover.resolve(t, a.assetSource(), a.assetId());
            name = found.name(); source = a.assetSource(); assetId = found.id();
        }
        if (name == null) throw bad("Name the affected item");
        jdbc.update("INSERT INTO ins_claim_assets (id, tenant_id, claim_id, asset_source, asset_id, asset_name, description) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), claimId, source, assetId, name, blank(a.description()));
    }

    @Transactional
    public ClaimResponse addAsset(TenantId t, UUID id, ClaimAssetRequest a) {
        ClaimResponse c = load(t, id, true);
        if (!ClaimRules.isOpen(c.status())) throw new HandyFlowException("This claim is " + c.status(), HttpStatus.CONFLICT, "INSURANCE_CLAIM_CLOSED");
        addAssetRow(t, id, a);
        event(t, id, "UPDATED", null, null, "Affected item added: " + (blank(a.assetName()) != null ? a.assetName().trim() : "linked asset"));
        return load(t, id, false);
    }

    @Transactional
    public ClaimResponse removeAsset(TenantId t, UUID id, UUID assetRowId) {
        ClaimResponse c = load(t, id, true);
        if (!ClaimRules.isOpen(c.status())) throw new HandyFlowException("This claim is " + c.status(), HttpStatus.CONFLICT, "INSURANCE_CLAIM_CLOSED");
        if (jdbc.update("DELETE FROM ins_claim_assets WHERE tenant_id = ? AND claim_id = ? AND id = ?", t.getValue(), id, assetRowId) == 0) throw new ResourceNotFoundException("InsClaimAsset", assetRowId.toString());
        event(t, id, "UPDATED", null, null, "Affected item removed");
        return load(t, id, false);
    }

    // ── documents ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DocumentResponse> documents(TenantId t, UUID id) {
        load(t, id, false);
        return jdbc.query("SELECT id, doc_type, file_name, content_type, size_bytes, uploaded_name, uploaded_at FROM ins_claim_documents WHERE tenant_id = ? AND claim_id = ? ORDER BY uploaded_at DESC",
                (rs, n) -> new DocumentResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6), rs.getObject(7, OffsetDateTime.class).toInstant()),
                t.getValue(), id);
    }

    @Transactional
    public DocumentResponse upload(TenantId t, UUID id, String docType, MultipartFile file) {
        ClaimResponse c = load(t, id, false);
        if (!ClaimRules.DOC_TYPES.contains(docType)) throw bad("Document type must be one of " + String.join(", ", ClaimRules.DOC_TYPES));
        if (file == null || file.isEmpty()) throw bad("Choose a file to upload");
        if (file.getSize() > InsPolicyDetailService.MAX_FILE_BYTES) throw bad("The file is larger than 15 MB");
        String name = InsPolicyDetailService.safeName(file.getOriginalFilename());
        byte[] bytes;
        try { bytes = file.getBytes(); } catch (IOException e) { throw bad("The file could not be read"); }
        String problem = FileSignatureRules.problem(name, Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES)), FileSignatureRules.DOCUMENT_TYPES);
        if (problem != null) throw bad(problem);
        String key;
        try { key = storage.store("insurance/" + t.getValue() + "/claims/" + id, name, file.getContentType(), bytes); }
        catch (IOException e) { throw new HandyFlowException("The file could not be stored. Please try again.", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_STORE_FAILED"); }
        UUID docId = UUID.randomUUID();
        UUID[] actorId = {null}; String[] actorName = {null};
        actor(actorId, actorName);
        jdbc.update("INSERT INTO ins_claim_documents (id, tenant_id, claim_id, doc_type, file_name, content_type, size_bytes, storage_key, uploaded_by, uploaded_name) VALUES (?,?,?,?,?,?,?,?,?,?)",
                docId, t.getValue(), id, docType, name, file.getContentType(), bytes.length, key, actorId[0], actorName[0]);
        event(t, id, "DOCUMENT", c.status(), c.status(), "Document added: " + name + " (" + docType + ")");
        return new DocumentResponse(docId, docType, name, file.getContentType(), bytes.length, actorName[0], java.time.Instant.now());
    }

    @Transactional(readOnly = true)
    public InsPolicyDetailService.Download download(TenantId t, UUID id, UUID docId) {
        load(t, id, false);
        record Row(String name, String type, String key) {}
        Row r = jdbc.query("SELECT file_name, content_type, storage_key FROM ins_claim_documents WHERE tenant_id = ? AND claim_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2), rs.getString(3)) : null, t.getValue(), id, docId);
        if (r == null) throw new ResourceNotFoundException("InsClaimDocument", docId.toString());
        try { return new InsPolicyDetailService.Download(r.name(), r.type(), storage.retrieve(r.key())); }
        catch (IOException e) { throw new HandyFlowException("The file could not be read from storage", HttpStatus.INTERNAL_SERVER_ERROR, "INSURANCE_READ_FAILED"); }
    }

    @Transactional
    public void deleteDocument(TenantId t, UUID id, UUID docId) {
        ClaimResponse c = load(t, id, false);
        record Row(String name, String key) {}
        Row r = jdbc.query("SELECT file_name, storage_key FROM ins_claim_documents WHERE tenant_id = ? AND claim_id = ? AND id = ?",
                rs -> rs.next() ? new Row(rs.getString(1), rs.getString(2)) : null, t.getValue(), id, docId);
        if (r == null) throw new ResourceNotFoundException("InsClaimDocument", docId.toString());
        jdbc.update("DELETE FROM ins_claim_documents WHERE tenant_id = ? AND claim_id = ? AND id = ?", t.getValue(), id, docId);
        event(t, id, "DOCUMENT", c.status(), c.status(), "Document removed: " + r.name());
        try { storage.delete(r.key()); } catch (IOException ignored) { /* the record is gone; a stray stored file is harmless */ }
    }

    // ── overview ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public ClaimTotals totals(TenantId t) {
        List<ClaimSummary> open = list(t, "open", null, null);
        BigDecimal reserve = open.stream().map(ClaimSummary::reserve).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ClaimTotals(open.size(), reserve, open.stream().filter(c -> !"NONE".equals(c.attention())).count());
    }
}
