package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.property.domain.model.Lease;
import za.co.handyflow.platform.property.domain.model.LeasePayment;
import za.co.handyflow.platform.property.domain.repository.LeasePaymentRepository;
import za.co.handyflow.platform.property.domain.repository.LeaseRepository;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Property's nightly and weekly jobs. Each runs on one node only (SchedulerLease), only for tenants who have the module, and one failing
 * lease or tenant never stops the rest. Tenants are no longer emailed by the calendar when a lease nears its end: the CPA window decides
 * when notice may be given, so staff are alerted instead and press send themselves (PropertyCommsService.cpaAlerts).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PropertyScheduler {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final LeaseRepository leaseRepository;
    private final LeasePaymentRepository leasePaymentRepository;
    private final JdbcTemplate jdbc;
    private final SchedulerLease schedulerLease;
    private final TenantFacade tenantFacade;
    private final FeatureGuard featureGuard;
    private final BillingRunService billing;
    private final PropertyCommsService comms;
    private final PropertyPrivacyService privacy;
    private final LateChargeService lateCharges;
    private final LeaseLifecycleService lifecycle;

    @Scheduled(cron = "0 0 6 * * *", zone = "Africa/Johannesburg")
    public void nightly() {
        schedulerLease.runExclusively("property-nightly", Duration.ofMinutes(45), () -> runNightly(LocalDate.now(SA)));
    }

    @Scheduled(cron = "0 0 7 * * MON", zone = "Africa/Johannesburg")
    public void weeklyDigest() {
        schedulerLease.runExclusively("property-digest", Duration.ofMinutes(20), () -> forEachTenant("digest", (t, today) -> comms.digest(t, today, false)));
    }

    /** Public so it can be called from a test or by an operator. */
    public void runNightly(LocalDate today) {
        rollEndedLeases(today);
        markOverduePayments(today);
        forEachTenant("lease-lifecycle", lifecycle::runSystemMoves);
        forEachTenant("billing", this::autoBill);
        forEachTenant("reminders", comms::runReminders);
        forEachTenant("cpa-alerts", comms::cpaAlerts);
        if (today.getDayOfMonth() == 1) forEachTenant("late-charges", (t, d) -> { LocalDate prev = d.minusMonths(1); lateCharges.run(t, prev.getYear(), prev.getMonthValue(), d, null); });
        forEachTenant("id-encryption", (t, d) -> privacy.encryptExistingIds(t));
        forEachTenant("retention", (t, d) -> privacy.runRetention(t, d, null));
    }

    private interface TenantJob { void run(TenantId tenantId, LocalDate today) throws Exception; }

    private void forEachTenant(String what, TenantJob job) {
        LocalDate today = LocalDate.now(SA);
        for (TenantDetails t : tenantFacade.findAllActive()) {
            TenantId id = TenantId.of(t.id());
            String previous = TenantContext.getTenantId();
            try {
                if (!featureGuard.hasModuleFor(id, "property") || !hasLeases(t.id())) continue;
                TenantContext.setTenantId(t.id().toString());
                job.run(id, today);
            } catch (Exception e) {
                log.error("[Property] {} failed for tenant={}: {}", what, t.id(), e.getMessage(), e);
            } finally {
                if (previous == null) TenantContext.clear(); else TenantContext.setTenantId(previous);
            }
        }
    }

    private boolean hasLeases(java.util.UUID tenantId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1 FROM leases WHERE tenant_id = ? LIMIT 1) x", Integer.class, tenantId);
        return n != null && n > 0;
    }

    /** When a tenant has automatic billing on and this month is not billed, bill it. It catches up on any day, not only the 1st. */
    private void autoBill(TenantId tenantId, LocalDate today) {
        if (billing.autoBillingDue(tenantId, today)) {
            var r = billing.post(tenantId, today.getYear(), today.getMonthValue(), null);
            log.info("[Property] tenant={} automatic billing run {}: {} charge(s), {} failed", tenantId.getValue(), r.status(), r.chargesMade(), r.failed());
        }
    }

    /** A fixed-term lease past its end date that was not renewed carries on month to month (Consumer Protection Act s14). Each lease is its own transaction. */
    private void rollEndedLeases(LocalDate today) {
        List<Lease> ended = leaseRepository.findAllActiveEndedBefore(today);
        for (Lease lease : ended) {
            try {
                lease.rollToMonthToMonth(today);
                leaseRepository.save(lease);
            } catch (Exception e) {
                log.error("[Property] Could not roll lease={} to month to month: {}", lease.getId(), e.getMessage(), e);
            }
        }
        if (!ended.isEmpty()) log.info("[Property] {} lease(s) past their end date carry on month to month", ended.size());
    }

    /** Keeps the old per-month rent view's OVERDUE flag in step. It sends nothing: tenants are reminded by PropertyCommsService.runReminders. */
    private void markOverduePayments(LocalDate today) {
        List<LeasePayment> pastDue = leasePaymentRepository.findAllPastDueUnmarked(today);
        for (LeasePayment payment : pastDue) {
            try {
                payment.markOverdue();
                leasePaymentRepository.save(payment);
            } catch (Exception e) {
                log.error("[Property] Failed to mark payment={} overdue: {}", payment.getId(), e.getMessage(), e);
            }
        }
        if (!pastDue.isEmpty()) log.info("[Property] Marked {} past-due payment(s) as overdue", pastDue.size());
    }
}
