package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.Assessment;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.PackageFacts;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.RequirementFacts;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputsProvider;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPackageRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRequirementRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

/** Gathers the facts for {@link SubmissionGateRules} from the tender's requirements and its newest package. */
@Service
@RequiredArgsConstructor
public class TenderSubmissionGate {

    private final TenderRequirementRepository requirementRepository;
    private final TenderPackageRepository packageRepository;
    private final PackageInputsProvider packageInputs;
    private final TenderApprovalService approvals;

    /** What stands in the way of submitting this tender, split into what cannot be overridden, what can, and what is only worth knowing. */
    @Transactional(readOnly = true)
    public Assessment assess(TenantId tenantId, Tender tender) {
        List<RequirementFacts> requirements = requirementRepository.findByTender(tenantId, tender.getId()).stream()
                .map(r -> new RequirementFacts(r.getDescription(), r.getStatus(), r.isMandatory(), r.isDisqualifying())).toList();
        PackageFacts latest = packageRepository.findByTender(tenantId, tender.getId()).stream().findFirst().map(pkg -> toFacts(tenantId, tender, pkg)).orElse(null);
        Assessment base = SubmissionGateRules.assess(requirements, latest);
        List<String> approvalBlockers = approvals.blockers(tenantId, tender);
        if (approvalBlockers.isEmpty()) return base;
        List<String> blockers = new java.util.ArrayList<>(base.blockers());
        blockers.addAll(approvalBlockers);
        return new Assessment(blockers, base.overridable(), base.notes());
    }

    /** The approved package and its approvals, for the audit entry written when the tender is submitted. */
    @Transactional(readOnly = true)
    public java.util.Map<String, Object> approvedRecord(TenantId tenantId, Tender tender) {
        return approvals.submittedRecord(tenantId, tender.getId());
    }

    private PackageFacts toFacts(TenantId tenantId, Tender tender, TenderPackage pkg) {
        List<String> reasons = PackageInputs.changes(PackageInputs.parse(pkg.getInputsFingerprint()), packageInputs.current(tenantId, tender));
        return new PackageFacts(pkg.getVersionNo(), pkg.isSubmissionReady(), !reasons.isEmpty(), reasons);
    }
}
