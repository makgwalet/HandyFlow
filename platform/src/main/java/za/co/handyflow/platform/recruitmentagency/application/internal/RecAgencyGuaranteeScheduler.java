package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyProfileRepository;

import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Closes the "happy path" half of the guarantee-period workflow flagged
 * as explicitly not built in the foundation pass (HandyFlow BOS
 * Discovery doc, Section 80) — a placement whose guarantee period
 * elapses without incident should transition to COMPLETED automatically,
 * not sit in PLACED forever waiting for a human to notice the date
 * passed.
 * <p>
 * THE UNHAPPY PATH — a candidate leaving within the guarantee window —
 * is deliberately NOT handled here. There is no signal anywhere in this
 * system that would tell a scheduled job a candidate resigned or was
 * let go; that's a real-world event only a human can report. See
 * RecruitmentAgencyService.failGuarantee() for that side of the
 * workflow, added in the same pass as this scheduler.
 * <p>
 * SCOPE ACROSS ALL TENANTS: unlike the per-tenant-scoped service
 * methods elsewhere in this module, a scheduled job legitimately needs
 * to sweep every tenant using this module — same pattern already
 * established for HandyFlow BOS Discovery doc's other cross-tenant
 * scheduled checks (Payroll Bureau's deadline generation is
 * per-request, not scheduled, but Fleet/Fuel/Earthmoving's compliance
 * schedulers all sweep across tenants the same way this does).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecAgencyGuaranteeScheduler {

    /** Only the app instance holding this lease runs the sweep, so several instances never both do it. */
    public static final String LOCK = "recruitmentagency-guarantee-sweep";

    private final RecAgencyProfileRepository profileRepo;
    private final RecAgencyGuaranteeSweeper sweeper;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 0 6 * * *", zone = "Africa/Johannesburg") // daily at 06:00 SAST
    public void sweepElapsedGuarantees() {
        lease.runExclusively(LOCK, Duration.ofMinutes(30), this::sweepAllTenants);
    }

    /**
     * One transaction per company (hardening patch). Before, a single transaction covered every company, so one bad placement rolled
     * back the whole night's work for all of them. Now a failure is logged and the next company still runs.
     */
    void sweepAllTenants() {
        List<UUID> tenantIds = profileRepo.findAll().stream().map(p -> p.getTenantId()).toList();
        int completed = 0;
        int failed = 0;
        for (UUID tenantId : tenantIds) {
            try {
                completed += sweeper.sweepTenant(tenantId);
            } catch (Exception e) {
                failed++;
                log.error("[RecruitmentAgency] Guarantee sweep failed for tenant={}: {}", tenantId, e.getMessage(), e);
            }
        }
        if (completed > 0 || failed > 0) {
            log.info("[RecruitmentAgency] Guarantee sweep completed {} placement(s) across {} tenant(s), {} tenant(s) failed",
                    completed, tenantIds.size(), failed);
        }
    }
}
