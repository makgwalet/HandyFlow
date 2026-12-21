package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceDeadline;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceDeadlineRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Keeps every client's deadlines up to date without anyone opening the client: rolls the obligations' due dates forward 12 months, turns registration
 * expiries into renewal deadlines, and marks deadlines that are still open a week after their date as missed. Each client is done on its own, so
 * one bad client never stops the rest.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ComplianceDeadlineMaintenanceService {

    static final int MONTHS_AHEAD = 12;

    private final ComplianceClientRepository clients;
    private final ClientDeadlineGenerationService generation;
    private final RegistrationExpiryDeadlineService expiry;
    private final ClientComplianceDeadlineRepository deadlines;
    private final FeatureGuard featureGuard;

    public record Result(int clients, int created, int cancelled, int renewalsCreated, int renewalsCancelled, int missed, int failed) {}

    /** Every tenant that has active clients and still has the module. Called nightly. */
    public void runAll(LocalDate today) {
        for (UUID id : clients.activeTenantIds()) {
            TenantId tenantId = TenantId.of(id);
            try {
                if (!featureGuard.hasModuleFor(tenantId, "complianceservices")) continue;
                Result r = runForTenant(tenantId, today);
                log.info("[ComplianceServices] deadlines for tenant {}: {} clients, {} created, {} cancelled, {} renewals, {} missed, {} failed",
                        id, r.clients(), r.created(), r.cancelled(), r.renewalsCreated(), r.missed(), r.failed());
            } catch (RuntimeException e) {
                log.warn("[ComplianceServices] deadlines for tenant {} failed: {}", id, e.getMessage());
            }
        }
    }

    public Result runForTenant(TenantId tenantId, LocalDate today) {
        int n = 0, created = 0, cancelled = 0, rc = 0, rx = 0, failed = 0;
        for (UUID clientId : clients.activeClientIds(tenantId)) {
            n++;
            try {
                try {
                    var g = generation.generate(tenantId, clientId, MONTHS_AHEAD, null, today);
                    created += g.created();
                    cancelled += g.cancelled();
                } catch (HandyFlowException e) {
                    if (!"DEADLINES_NO_OBLIGATIONS".equals(e.getErrorCode())) throw e;     // a client with no obligations yet is normal
                }
                var x = expiry.sync(tenantId, clientId);
                rc += x.created();
                rx += x.cancelled();
            } catch (RuntimeException e) {
                failed++;
                log.warn("[ComplianceServices] deadlines for client {} failed: {}", clientId, e.getMessage());
            }
        }
        return new Result(n, created, cancelled, rc, rx, markMissed(tenantId, today), failed);
    }

    /** Still open more than a week after the date. Stays on the work queue and in every list; done can still be ticked later. */
    public int markMissed(TenantId tenantId, LocalDate today) {
        int missed = 0;
        for (ClientComplianceDeadline d : deadlines.findPendingDueBy(tenantId, today.minusDays(ClientComplianceDeadline.MISSED_AFTER_DAYS + 1L))) {
            if (!d.shouldBeMissed(today)) continue;
            d.markMissed();
            deadlines.save(d);
            missed++;
        }
        return missed;
    }
}
