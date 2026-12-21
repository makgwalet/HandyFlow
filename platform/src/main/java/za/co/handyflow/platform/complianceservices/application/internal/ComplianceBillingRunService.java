package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceAgreement;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceAgreementRepository;
import za.co.handyflow.platform.complianceservices.dto.BillingDtos.EventView;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The overnight billing run, and the "raise everything that is due" button.
 * <p>
 * Overnight, for every active agreement: renew it if its term ended and it is set to renew (with the yearly increase), then make
 * the bills that are missing. It never raises an invoice by itself: raising stays a person's click, in bulk or one at a time.
 * Each agreement and each bill is done on its own, so one bad record never stops the rest.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ComplianceBillingRunService {

    private final ComplianceAgreementRepository agreements;
    private final ComplianceAgreementService agreementService;
    private final ComplianceBillingService billing;
    private final FeatureGuard featureGuard;

    public record Result(int agreements, int renewed, int billsMade, int failed) {}

    public record Problem(UUID eventId, String client, String agreement, String message) {}

    public record RaiseResult(int raised, int failed, List<Problem> problems) {}

    /** Every tenant that has an active agreement and still has the module. Called nightly. */
    public void runAll(LocalDate today) {
        for (UUID id : agreements.activeTenantIds()) {
            TenantId tenantId = TenantId.of(id);
            try {
                if (!featureGuard.hasModuleFor(tenantId, "complianceservices")) continue;
                Result r = runForTenant(tenantId, today);
                log.info("[ComplianceServices] billing run for tenant {}: {} agreements, {} renewed, {} bills made, {} failed", id, r.agreements(), r.renewed(), r.billsMade(), r.failed());
            } catch (RuntimeException e) {
                log.warn("[ComplianceServices] billing run for tenant {} failed: {}", id, e.getMessage());
            }
        }
    }

    public Result runForTenant(TenantId tenantId, LocalDate today) {
        int n = 0, renewed = 0, made = 0, failed = 0;
        for (ComplianceAgreement a : agreements.findActiveForTenant(tenantId)) {
            n++;
            try {
                if (agreementService.renewIfDue(tenantId, a.getId(), today) > 0) renewed++;
                made += billing.generate(tenantId, a.getClientId(), a.getId(), today).created();
            } catch (RuntimeException e) {
                failed++;
                log.warn("[ComplianceServices] billing run for agreement {} failed: {}", a.getId(), e.getMessage());
            }
        }
        return new Result(n, renewed, made, failed);
    }

    /**
     * Raises every bill that can be raised today as a draft invoice. Bills that cannot be raised (the client has no customer yet, say) are left
     * out of the count and listed with the reason, so the person knows what is still to do.
     */
    public RaiseResult raiseDue(TenantId tenantId, UUID by, LocalDate today) {
        int raised = 0;
        List<Problem> problems = new ArrayList<>();
        for (EventView e : billing.listAll(tenantId, "DUE", today)) {
            if (e.blocked() != null) {
                problems.add(new Problem(e.id(), e.clientName(), e.agreementNumber(), e.blocked()));
                continue;
            }
            try {
                billing.raise(tenantId, e.clientId(), e.id(), by, today);
                raised++;
            } catch (RuntimeException ex) {
                problems.add(new Problem(e.id(), e.clientName(), e.agreementNumber(), ex.getMessage()));
            }
        }
        return new RaiseResult(raised, problems.size(), problems);
    }
}
