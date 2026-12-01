package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.PackageFacts;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputsProvider;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.model.TenderRequirement;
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

    /** What stands in the way of submitting this tender, in words; empty when nothing does. */
    @Transactional(readOnly = true)
    public List<String> issues(TenantId tenantId, Tender tender) {
        List<String> statuses = requirementRepository.findByTender(tenantId, tender.getId()).stream().map(TenderRequirement::getStatus).toList();
        PackageFacts latest = packageRepository.findByTender(tenantId, tender.getId()).stream().findFirst().map(pkg -> toFacts(tenantId, tender, pkg)).orElse(null);
        return SubmissionGateRules.issues(statuses, latest);
    }

    private PackageFacts toFacts(TenantId tenantId, Tender tender, TenderPackage pkg) {
        List<String> reasons = PackageInputs.changes(PackageInputs.parse(pkg.getInputsFingerprint()), packageInputs.current(tenantId, tender));
        return new PackageFacts(pkg.getVersionNo(), pkg.isSubmissionReady(), !reasons.isEmpty(), reasons);
    }
}
