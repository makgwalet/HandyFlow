package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** The record of a joint audit kept on an engagement: the firms, the division of work, cross-reviews and differences of opinion. */
@Service("auditPracticeJointAuditService")
@RequiredArgsConstructor
public class JointAuditService {

    public record Arrangement(LocalDate agreementOn, String agreementRef, String disputeProcess, LocalDate archiveConfirmedOn) {}
    public record Firm(UUID id, String name, boolean own, String partner, LocalDate independenceOn, LocalDate qualityCheckedOn, String qualityNote) {}
    public record Allocation(UUID id, String area, String basis, UUID firmId, String firmName, LocalDate agreedOn, LocalDate toldGovernanceOn) {}
    public record CrossReview(UUID id, String stage, UUID firmId, String firmName, String method, String itemsReviewed, String reviewer, LocalDate reviewedOn) {}
    public record Difference(UUID id, String topic, String detail, LocalDate raisedOn, String status, String resolution, LocalDate resolvedOn) {}
    public record Overview(boolean joint, Arrangement arrangement, List<Firm> firms, List<Allocation> allocations, List<CrossReview> crossReviews, List<Difference> differences, List<String> openPoints) {}

    public record ArrangementBody(LocalDate agreementOn, String agreementRef, String disputeProcess, LocalDate archiveConfirmedOn) {}
    public record FirmBody(String name, Boolean own, String partner, LocalDate independenceOn, LocalDate qualityCheckedOn, String qualityNote) {}
    public record AllocationBody(String area, String basis, UUID firmId, LocalDate agreedOn, LocalDate toldGovernanceOn) {}
    public record CrossReviewBody(String stage, UUID firmId, String method, String itemsReviewed, String reviewer, LocalDate reviewedOn) {}
    public record DifferenceBody(String topic, String detail, LocalDate raisedOn) {}
    public record ResolveBody(String status, String resolution, LocalDate resolvedOn) {}

    private final JdbcTemplate jdbc;

    private static LocalDate today() { return BusinessTime.today(BusinessTime.DEFAULT_ZONE, Instant.now()); }

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        engagementStatus(t, engagementId);
        List<Object[]> j = jdbc.query("SELECT id, agreement_on, agreement_ref, dispute_process, archive_confirmed_on FROM ap_joint_audits WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class)}, t.getValue(), engagementId);
        if (j.isEmpty()) return new Overview(false, null, List.of(), List.of(), List.of(), List.of(), List.of());
        UUID jid = (UUID) j.get(0)[0];
        Arrangement a = new Arrangement((LocalDate) j.get(0)[1], (String) j.get(0)[2], (String) j.get(0)[3], (LocalDate) j.get(0)[4]);
        List<Firm> firms = jdbc.query("SELECT id, firm_name, is_own, partner_name, independence_on, quality_checked_on, quality_note FROM ap_joint_firms WHERE tenant_id = ? AND joint_id = ? ORDER BY is_own DESC, created_at",
                (rs, i) -> new Firm(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), rs.getString(7)), t.getValue(), jid);
        Map<UUID, String> names = new HashMap<>();
        for (Firm f : firms) names.put(f.id(), f.name());
        List<Allocation> allocs = jdbc.query("SELECT id, area, basis, firm_id, agreed_on, told_governance_on FROM ap_joint_allocations WHERE tenant_id = ? AND joint_id = ? ORDER BY created_at",
                (rs, i) -> { UUID fid = rs.getObject(4, UUID.class); return new Allocation(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), fid, fid == null ? null : names.get(fid), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class)); }, t.getValue(), jid);
        List<CrossReview> crs = jdbc.query("SELECT id, stage, firm_id, method, items_reviewed, reviewer_name, reviewed_on FROM ap_joint_crossreviews WHERE tenant_id = ? AND joint_id = ? ORDER BY reviewed_on, created_at",
                (rs, i) -> new CrossReview(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), names.get(rs.getObject(3, UUID.class)), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class)), t.getValue(), jid);
        List<Difference> diffs = jdbc.query("SELECT id, topic, detail, raised_on, status, resolution, resolved_on FROM ap_joint_differences WHERE tenant_id = ? AND joint_id = ? ORDER BY raised_on, created_at",
                (rs, i) -> new Difference(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class)), t.getValue(), jid);

        Set<String> wp = new HashSet<>();
        int inquiry = 0;
        for (CrossReview c : crs) { if ("WORKING_PAPER_REVIEW".equals(c.method())) wp.add(JointAuditRules.reviewKey(c.stage(), c.firmName())); else inquiry++; }
        List<String> noInd = new ArrayList<>(), noQm = new ArrayList<>(), all = new ArrayList<>();
        boolean own = false;
        for (Firm f : firms) { all.add(f.name()); own |= f.own(); if (f.independenceOn() == null) noInd.add(f.name()); if (f.qualityCheckedOn() == null) noQm.add(f.name()); }
        int notAgreed = 0, notTold = 0, open = 0, unresolved = 0;
        for (Allocation x : allocs) { if (x.agreedOn() == null) notAgreed++; if (x.toldGovernanceOn() == null) notTold++; }
        for (Difference d : diffs) { if ("OPEN".equals(d.status())) open++; if ("UNRESOLVED".equals(d.status())) unresolved++; }
        List<String> points = JointAuditRules.openPoints(new JointAuditRules.Facts(a.agreementOn() != null || (a.agreementRef() != null && !a.agreementRef().isBlank()),
                a.disputeProcess() != null && !a.disputeProcess().isBlank(), all, own, noInd, noQm, allocs.size(), notAgreed, notTold, wp, inquiry, open, unresolved, a.archiveConfirmedOn() != null));
        return new Overview(true, a, firms, allocs, crs, diffs, points);
    }

    @Transactional
    public Overview setArrangement(TenantId t, UUID engagementId, ArrangementBody b, UUID by) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        bad(JointAuditRules.arrangementProblem(b.agreementOn(), b.agreementRef(), b.disputeProcess(), today()));
        if (b.archiveConfirmedOn() != null && b.archiveConfirmedOn().isAfter(today())) bad("The archiving date cannot be in the future");
        jdbc.update("INSERT INTO ap_joint_audits (tenant_id, engagement_id, created_by) VALUES (?, ?, ?) ON CONFLICT (engagement_id) DO NOTHING", t.getValue(), engagementId, by);
        jdbc.update("UPDATE ap_joint_audits SET agreement_on = ?, agreement_ref = ?, dispute_process = ?, archive_confirmed_on = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ?",
                b.agreementOn(), blank(b.agreementRef()), blank(b.disputeProcess()), b.archiveConfirmedOn(), t.getValue(), engagementId);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview addFirm(TenantId t, UUID engagementId, FirmBody b) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        bad(JointAuditRules.firmProblem(b.name(), b.partner(), b.independenceOn(), b.qualityCheckedOn(), b.qualityNote(), today()));
        boolean own = Boolean.TRUE.equals(b.own());
        if (own && count("SELECT count(*) FROM ap_joint_firms WHERE tenant_id = ? AND joint_id = ? AND is_own", t.getValue(), jid) > 0) bad("Your own firm is already on the list");
        if (count("SELECT count(*) FROM ap_joint_firms WHERE tenant_id = ? AND joint_id = ? AND lower(firm_name) = lower(?)", t.getValue(), jid, b.name().trim()) > 0) bad("That firm is already on the list");
        jdbc.update("INSERT INTO ap_joint_firms (tenant_id, joint_id, firm_name, is_own, partner_name, independence_on, quality_checked_on, quality_note) VALUES (?,?,?,?,?,?,?,?)",
                t.getValue(), jid, b.name().trim(), own, blank(b.partner()), b.independenceOn(), b.qualityCheckedOn(), blank(b.qualityNote()));
        return overview(t, engagementId);
    }

    @Transactional
    public Overview removeFirm(TenantId t, UUID engagementId, UUID firmId) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        if (count("SELECT count(*) FROM ap_joint_allocations WHERE tenant_id = ? AND joint_id = ? AND firm_id = ?", t.getValue(), jid, firmId) > 0
                || count("SELECT count(*) FROM ap_joint_crossreviews WHERE tenant_id = ? AND joint_id = ? AND firm_id = ?", t.getValue(), jid, firmId) > 0)
            bad("This firm has work or reviews recorded against it, so it cannot be removed");
        int n = jdbc.update("DELETE FROM ap_joint_firms WHERE tenant_id = ? AND joint_id = ? AND id = ?", t.getValue(), jid, firmId);
        if (n == 0) throw new ResourceNotFoundException("Firm", firmId.toString());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview addAllocation(TenantId t, UUID engagementId, AllocationBody b) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        bad(JointAuditRules.allocationProblem(b.area(), b.basis(), b.agreedOn(), b.toldGovernanceOn(), today()));
        if (b.firmId() != null) firmExists(t, jid, b.firmId());
        jdbc.update("INSERT INTO ap_joint_allocations (tenant_id, joint_id, area, basis, firm_id, agreed_on, told_governance_on) VALUES (?,?,?,?,?,?,?)",
                t.getValue(), jid, b.area().trim(), b.basis(), b.firmId(), b.agreedOn(), b.toldGovernanceOn());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview removeAllocation(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        if (jdbc.update("DELETE FROM ap_joint_allocations WHERE tenant_id = ? AND joint_id = ? AND id = ?", t.getValue(), jid, id) == 0) throw new ResourceNotFoundException("Allocation", id.toString());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview addCrossReview(TenantId t, UUID engagementId, CrossReviewBody b) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        bad(JointAuditRules.crossReviewProblem(b.stage(), b.method(), b.itemsReviewed(), b.reviewer(), b.reviewedOn(), today()));
        if (b.firmId() == null) bad("Say whose work was reviewed");
        firmExists(t, jid, b.firmId());
        jdbc.update("INSERT INTO ap_joint_crossreviews (tenant_id, joint_id, stage, firm_id, method, items_reviewed, reviewer_name, reviewed_on) VALUES (?,?,?,?,?,?,?,?)",
                t.getValue(), jid, b.stage(), b.firmId(), b.method(), b.itemsReviewed().trim(), b.reviewer().trim(), b.reviewedOn());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview addDifference(TenantId t, UUID engagementId, DifferenceBody b, UUID by) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        bad(JointAuditRules.differenceProblem(b.topic(), b.detail(), b.raisedOn(), today()));
        jdbc.update("INSERT INTO ap_joint_differences (tenant_id, joint_id, topic, detail, raised_on, created_by) VALUES (?,?,?,?,?,?)", t.getValue(), jid, b.topic().trim(), blank(b.detail()), b.raisedOn(), by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview resolveDifference(TenantId t, UUID engagementId, UUID id, ResolveBody b) {
        bad(WorkpaperRules.openProblem(engagementStatus(t, engagementId)));
        UUID jid = joint(t, engagementId);
        List<Object[]> d = jdbc.query("SELECT status, raised_on FROM ap_joint_differences WHERE tenant_id = ? AND joint_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, LocalDate.class)}, t.getValue(), jid, id);
        if (d.isEmpty()) throw new ResourceNotFoundException("Difference of opinion", id.toString());
        bad(JointAuditRules.resolveProblem((String) d.get(0)[0], b.status(), b.resolution(), b.resolvedOn(), (LocalDate) d.get(0)[1], today()));
        jdbc.update("UPDATE ap_joint_differences SET status = ?, resolution = ?, resolved_on = ? WHERE tenant_id = ? AND id = ? AND status = 'OPEN'", b.status(), b.resolution().trim(), b.resolvedOn(), t.getValue(), id);
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private UUID joint(TenantId t, UUID engagementId) {
        List<UUID> r = jdbc.query("SELECT id FROM ap_joint_audits WHERE tenant_id = ? AND engagement_id = ?", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), engagementId);
        if (r.isEmpty()) throw new HandyFlowException("This engagement is not recorded as a joint audit yet. Save the arrangement first", HttpStatus.BAD_REQUEST, "INVALID");
        return r.get(0);
    }

    private void firmExists(TenantId t, UUID jid, UUID firmId) {
        if (count("SELECT count(*) FROM ap_joint_firms WHERE tenant_id = ? AND joint_id = ? AND id = ?", t.getValue(), jid, firmId) == 0) bad("That firm is not on this joint audit");
    }

    private String engagementStatus(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
