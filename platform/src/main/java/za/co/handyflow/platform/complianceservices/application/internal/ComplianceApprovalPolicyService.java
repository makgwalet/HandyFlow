package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ApprovalPolicy;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceApprovalSettings;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceApprovalSettingsRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The practice's approval settings, and the checks that depend on them. */
@Service
@RequiredArgsConstructor
public class ComplianceApprovalPolicyService {

    private final ComplianceApprovalSettingsRepository settings;

    public record View(boolean strictSelfApproval) {}

    @Transactional(readOnly = true)
    public boolean strict(TenantId tenantId) {
        return settings.findOne(tenantId).map(ComplianceApprovalSettings::isStrictSelfApproval).orElse(false);
    }

    @Transactional(readOnly = true)
    public View get(TenantId tenantId) { return new View(strict(tenantId)); }

    @Transactional
    public View put(TenantId tenantId, boolean strict, UUID by) {
        ComplianceApprovalSettings s = settings.findOne(tenantId).orElseGet(() -> ComplianceApprovalSettings.blank(tenantId));
        s.apply(strict, by);
        settings.save(s);
        return new View(strict);
    }

    /** Refuses (403) when strict approval is on and the reviewer wrote or sent the work. */
    public void requireNotSelf(TenantId tenantId, UUID reviewer, UUID... makers) {
        String problem = ApprovalPolicy.selfApprovalProblem(strict(tenantId), reviewer, makers);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "SELF_APPROVAL_NOT_ALLOWED");
    }
}
