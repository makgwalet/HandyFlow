package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.Stage;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.State;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputsProvider;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderApproval;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderApprovalRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPackageRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPricingLineRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPricingRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.dto.TenderApprovalResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pricing approval, technical review and final package approval for a tender (decision 3 of 2026-12-01).
 * <p>
 * An approval records a fingerprint of exactly what was approved. It counts only while today's fingerprint still equals it: {@link #reconcile} compares them and
 * marks an approval INVALIDATED (with the reason, kept in the history) the moment the work has moved on. Reconcile runs whenever approvals are read, given, or
 * checked at the submission gate, so a stale approval can never be used. It is the check that decides; it does not rely on every edit remembering to call it.
 * The final approval's fingerprint includes the pricing and technical approvals it rests on, so ending either of those ends it too.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenderApprovalService {

    private final TenderRepository tenderRepository;
    private final TenderApprovalRepository approvals;
    private final TenderPackageRepository packages;
    private final TenderPricingRepository pricing;
    private final TenderPricingLineRepository pricingLines;
    private final PackageInputsProvider inputs;
    private final TenderAuditLog audit;

    // ── Reading ──────────────────────────────────────────────────────────────

    @Transactional
    public TenderApprovalResponse status(TenantId tenantId, UUID tenderId) {
        Tender tender = find(tenantId, tenderId);
        reconcile(tenantId, tender);
        List<TenderApproval> all = approvals.findByTender(tenantId, tenderId);
        Map<Stage, State> states = states(all);
        List<TenderApprovalResponse.Step> steps = new ArrayList<>();
        for (Stage stage : Stage.values()) {
            List<TenderApproval> mine = all.stream().filter(a -> a.getStage().equals(stage.name())).toList();
            TenderApproval newest = mine.isEmpty() ? null : mine.get(0);
            boolean applicable = stage != Stage.PRICING || tender.isRequiresPricing();
            steps.add(new TenderApprovalResponse.Step(stage.name(), stage.label(), stage.role(), stage.authority(), applicable,
                    states.getOrDefault(stage, State.NONE).name(), newest == null ? null : newest.getId(), newest == null ? null : newest.getDecidedBy(),
                    newest == null ? null : newest.getDecidedAt(), newest == null ? null : newest.getNote(), newest == null ? null : newest.getInvalidatedReason(),
                    mine.stream().map(a -> new TenderApprovalResponse.Entry(a.getId(), a.getStatus(), a.getDecidedBy(), a.getDecidedAt(), a.getNote(),
                            a.getInvalidatedAt(), a.getInvalidatedReason())).toList()));
        }
        List<String> blockers = TenderApprovalRules.blockers(true, tender.isRequiresPricing(), states);
        return new TenderApprovalResponse(tenderId, tender.isApprovalsRequired(), tender.isRequiresPricing(), blockers.isEmpty(), steps,
                tender.isApprovalsRequired() ? blockers : List.of());
    }

    /** What stops the tender being submitted for want of approvals. Empty when approvals are not required for this tender. Not overridable. */
    @Transactional
    public List<String> blockers(TenantId tenantId, Tender tender) {
        if (!tender.isApprovalsRequired()) return List.of();
        reconcile(tenantId, tender);
        return TenderApprovalRules.blockers(true, tender.isRequiresPricing(), states(approvals.findByTender(tenantId, tender.getId())));
    }

    /** The approved package and the approvals it rests on, for the audit entry written when the tender is submitted. Empty when there is no final approval. */
    @Transactional(readOnly = true)
    public Map<String, Object> submittedRecord(TenantId tenantId, UUID tenderId) {
        Map<String, Object> out = new LinkedHashMap<>();
        approvals.findByTender(tenantId, tenderId).stream().filter(a -> a.isApproved() && Stage.FINAL_PACKAGE.name().equals(a.getStage())).findFirst().ifPresent(a -> {
            out.put("finalApprovalId", a.getId().toString());
            out.put("finalApprovedBy", a.getDecidedBy().toString());
            if (a.getPackageId() != null) out.put("approvedPackageId", a.getPackageId().toString());
            if (a.getPackageSha256() != null) out.put("approvedPackageSha256", a.getPackageSha256());
            if (a.getPricingApprovalId() != null) out.put("pricingApprovalId", a.getPricingApprovalId().toString());
            if (a.getTechnicalApprovalId() != null) out.put("technicalApprovalId", a.getTechnicalApprovalId().toString());
        });
        return out;
    }

    // ── Deciding ─────────────────────────────────────────────────────────────

    @Transactional
    public TenderApprovalResponse approve(TenantId tenantId, UUID tenderId, Stage stage, String note, UUID by, Set<String> authorities) {
        Tender tender = findOpen(tenantId, tenderId);
        reconcile(tenantId, tender);
        TenderPackage pkg = packages.findByTender(tenantId, tenderId).stream().findFirst().orElse(null);

        String problem = TenderApprovalRules.approvalProblem(stage, by, contributors(tenantId, tender, stage, pkg), authorities);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "APPROVAL_NOT_ALLOWED");

        List<TenderApproval> all = approvals.findByTender(tenantId, tenderId);
        Map<Stage, State> states = states(all);
        if (states.getOrDefault(stage, State.NONE) == State.APPROVED) {
            throw new HandyFlowException("The " + stage.subject() + " is already approved as it stands.", HttpStatus.CONFLICT, "ALREADY_APPROVED");
        }
        PackageInputs now = inputs.current(tenantId, tender);
        UUID pricingApproval = currentId(all, Stage.PRICING), technicalApproval = currentId(all, Stage.TECHNICAL_REVIEW);

        String subject;
        switch (stage) {
            case PRICING -> {
                if (!tender.isRequiresPricing()) throw new HandyFlowException("This tender does not need a price, so there is nothing to approve.", HttpStatus.CONFLICT, "NOTHING_TO_APPROVE");
                if (pricingLines.findByTender(tenantId, tenderId).isEmpty()) {
                    throw new HandyFlowException("There is no pricing to approve yet: the price schedule has no lines.", HttpStatus.CONFLICT, "NOTHING_TO_APPROVE");
                }
                subject = TenderApprovalRules.pricingSubject(now);
            }
            case TECHNICAL_REVIEW -> subject = TenderApprovalRules.technicalSubject(now);
            default -> {
                boolean outOfDate = pkg != null && !PackageInputs.changes(PackageInputs.parse(pkg.getInputsFingerprint()), now).isEmpty();
                List<String> missing = TenderApprovalRules.finalPrerequisites(tender.isRequiresPricing(), pkg != null, pkg != null && pkg.isSubmissionReady(), outOfDate, states);
                if (!missing.isEmpty()) throw new HandyFlowException("The package cannot be given its final approval yet: " + String.join(" ", missing), HttpStatus.CONFLICT, "APPROVAL_PREREQUISITES");
                subject = TenderApprovalRules.finalSubject(pkg.getId(), pkg.getFileSha256(), PackageInputs.parse(pkg.getInputsFingerprint()),
                        tender.isRequiresPricing() ? pricingApproval : null, technicalApproval);
            }
        }
        TenderApproval row = stage == Stage.FINAL_PACKAGE
                ? TenderApproval.approved(tenantId, tenderId, stage.name(), subject, pkg.getId(), pkg.getFileSha256(), tender.isRequiresPricing() ? pricingApproval : null, technicalApproval, note, by)
                : TenderApproval.approved(tenantId, tenderId, stage.name(), subject, null, null, null, null, note, by);
        approvals.save(row);
        audit.tender(tenantId, "TENDER_APPROVAL_GIVEN", tenderId, TenderAuditLog.details(),
                TenderAuditLog.details("stage", stage.name(), "approvalId", row.getId(), "subjectVersion", subject, "packageId", row.getPackageId(),
                        "packageSha256", row.getPackageSha256(), "note", row.getNote()));
        log.info("Tender approval given tender={} stage={} by={} tenant={}", tenderId, stage, by, tenantId);
        return status(tenantId, tenderId);
    }

    @Transactional
    public TenderApprovalResponse reject(TenantId tenantId, UUID tenderId, Stage stage, String reason, UUID by, Set<String> authorities) {
        Tender tender = findOpen(tenantId, tenderId);
        reconcile(tenantId, tender);
        String problem = TenderApprovalRules.rejectionProblem(stage, authorities, reason);
        if (problem != null) throw new HandyFlowException(problem, problem.startsWith("You do not") ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST, "REJECTION_NOT_ALLOWED");

        List<TenderApproval> all = approvals.findByTender(tenantId, tenderId);
        for (TenderApproval a : all) {
            if (a.isApproved() && a.getStage().equals(stage.name())) {
                a.invalidate("Rejected afterwards: " + reason.trim());
                approvals.save(a);
            }
        }
        TenderApproval row = TenderApproval.rejected(tenantId, tenderId, stage.name(), null, reason, by);
        approvals.save(row);
        audit.tender(tenantId, "TENDER_APPROVAL_REJECTED", tenderId, TenderAuditLog.details(), TenderAuditLog.details("stage", stage.name(), "approvalId", row.getId(), "reason", row.getNote()));
        reconcile(tenantId, tender);     // a rejected pricing or review ends the final approval that rested on it
        return status(tenantId, tenderId);
    }

    /** Administrator switch. Turning approvals off for a tender needs a reason; the change is audited either way. */
    @Transactional
    public TenderApprovalResponse setRequired(TenantId tenantId, UUID tenderId, boolean required, String reason, UUID by) {
        Tender tender = find(tenantId, tenderId);
        if (!required && (reason == null || reason.trim().length() < TenderApprovalRules.MIN_REASON_LENGTH)) {
            throw new HandyFlowException("Give a reason of at least " + TenderApprovalRules.MIN_REASON_LENGTH + " characters for switching approvals off.", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
        boolean was = tender.isApprovalsRequired();
        try {
            tender.setApprovalsRequired(required, by);
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.CONFLICT, "TENDER_LOCKED");
        }
        tenderRepository.save(tender);
        audit.tender(tenantId, "TENDER_APPROVALS_REQUIRED_CHANGED", tenderId, TenderAuditLog.details("required", was), TenderAuditLog.details("required", required, "reason", reason));
        return status(tenantId, tenderId);
    }

    // ── Keeping approvals honest ─────────────────────────────────────────────

    /**
     * Ends every approval whose subject has changed since it was given. Pricing and technical review first, then the final approval, whose fingerprint depends
     * on them. Each ended approval is audited with the reason. Called before any read or decision, and at the submission gate.
     */
    @Transactional
    public void reconcile(TenantId tenantId, Tender tender) {
        List<TenderApproval> all = approvals.findByTender(tenantId, tender.getId());
        if (all.stream().noneMatch(TenderApproval::isApproved)) return;
        PackageInputs now = inputs.current(tenantId, tender);
        TenderPackage pkg = packages.findByTender(tenantId, tender.getId()).stream().findFirst().orElse(null);

        for (Stage stage : List.of(Stage.PRICING, Stage.TECHNICAL_REVIEW)) {
            TenderApproval a = inForce(all, stage);
            if (a != null && !a.getSubjectVersion().equals(stage == Stage.PRICING ? TenderApprovalRules.pricingSubject(now) : TenderApprovalRules.technicalSubject(now))) end(tenantId, a, stage);
        }
        TenderApproval fin = inForce(all, Stage.FINAL_PACKAGE);
        if (fin != null) {
            UUID p = tender.isRequiresPricing() ? currentId(all, Stage.PRICING) : null, t = currentId(all, Stage.TECHNICAL_REVIEW);
            String subject = pkg == null ? null : TenderApprovalRules.finalSubject(pkg.getId(), pkg.getFileSha256(), PackageInputs.parse(pkg.getInputsFingerprint()), p, t);
            if (subject == null || !subject.equals(fin.getSubjectVersion())) end(tenantId, fin, Stage.FINAL_PACKAGE);
        }
    }

    private void end(TenantId tenantId, TenderApproval a, Stage stage) {
        a.invalidate(TenderApprovalRules.invalidationReason(stage));
        approvals.save(a);
        audit.tender(tenantId, "TENDER_APPROVAL_INVALIDATED", a.getTenderId(), TenderAuditLog.details("stage", a.getStage(), "approvalId", a.getId(), "status", TenderApproval.APPROVED),
                TenderAuditLog.details("status", TenderApproval.INVALIDATED, "reason", a.getInvalidatedReason()));
        log.info("Tender approval ended tender={} stage={} approval={} tenant={}", a.getTenderId(), a.getStage(), a.getId(), tenantId);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /**
     * People who prepared the thing being approved, who therefore may not approve it. Pricing: whoever created or last changed the schedule or any line.
     * Technical: whoever created or last changed the tender record, and whoever built the package. Final: whoever built the package.
     */
    private Set<UUID> contributors(TenantId tenantId, Tender tender, Stage stage, TenderPackage pkg) {
        Set<UUID> out = new HashSet<>();
        switch (stage) {
            case PRICING -> {
                pricing.findByTender(tenantId, tender.getId()).ifPresent(p -> { add(out, p.getCreatedBy()); add(out, p.getUpdatedBy()); });
                pricingLines.findByTender(tenantId, tender.getId()).forEach(l -> { add(out, l.getCreatedBy()); add(out, l.getUpdatedBy()); });
            }
            case TECHNICAL_REVIEW -> {
                add(out, tender.getCreatedBy());
                add(out, tender.getUpdatedBy());
                if (pkg != null) add(out, pkg.getCreatedBy());
            }
            default -> { if (pkg != null) add(out, pkg.getCreatedBy()); }
        }
        return out;
    }

    private static void add(Set<UUID> set, UUID id) { if (id != null) set.add(id); }

    /** The newest decision per step decides its state; an APPROVED newest decision means the step is done. */
    private static Map<Stage, State> states(List<TenderApproval> newestFirst) {
        Map<Stage, State> out = new EnumMap<>(Stage.class);
        for (TenderApproval a : newestFirst) {
            Stage stage = Stage.valueOf(a.getStage());
            if (out.containsKey(stage)) continue;
            out.put(stage, switch (a.getStatus()) {
                case TenderApproval.APPROVED -> State.APPROVED;
                case TenderApproval.REJECTED -> State.REJECTED;
                default -> State.INVALIDATED;     // INVALIDATED, or SUPERSEDED where nothing newer remains in force
            });
        }
        return out;
    }

    private static TenderApproval inForce(List<TenderApproval> all, Stage stage) {
        return all.stream().filter(a -> a.isApproved() && a.getStage().equals(stage.name())).findFirst().orElse(null);
    }

    private static UUID currentId(List<TenderApproval> all, Stage stage) {
        TenderApproval a = inForce(all, stage);
        return a == null ? null : a.getId();
    }

    private Tender find(TenantId tenantId, UUID id) {
        return tenderRepository.findByIdForTenant(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Tender", id.toString()));
    }

    /** Approvals are given while the tender is still being prepared; once it is submitted its approvals are the record of what was approved. */
    private Tender findOpen(TenantId tenantId, UUID id) {
        Tender tender = find(tenantId, id);
        if (!tender.isPreparing()) {
            throw new HandyFlowException("Approvals can only be given while the tender is being prepared.", HttpStatus.CONFLICT, "TENDER_LOCKED");
        }
        return tender;
    }
}
