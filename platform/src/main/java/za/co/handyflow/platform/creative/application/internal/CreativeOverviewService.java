package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.creative.domain.model.CreRetainer;
import za.co.handyflow.platform.creative.domain.model.CreRetainerPeriod;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerPeriodRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.dto.OverviewResponse;
import za.co.handyflow.platform.creative.dto.ProfitabilityResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The studio at a glance: what is moving, what is stuck, what is late, what money is waiting, and how the last 90 days earned. */
@Service
@RequiredArgsConstructor
public class CreativeOverviewService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    static final int LOSS_JOBS_SHOWN = 5;

    private final CreJobRepository jobRepo;
    private final CreScopeChangeRepository scopeRepo;
    private final CreRetainerRepository retainerRepo;
    private final CreRetainerPeriodRepository periodRepo;
    private final CreativeProfitabilityService profitability;

    @Transactional(readOnly = true)
    public OverviewResponse overview(TenantId tenantId) {
        LocalDate today = LocalDate.now(SAST);

        long overdue = jobRepo.countOverdueFor(tenantId, today);
        long dueSoon = jobRepo.countDueBetween(tenantId, today, today.plusDays(7));
        long stale = jobRepo.countAwaitingSince(tenantId, Instant.now().minus(7, ChronoUnit.DAYS));

        List<CreRetainer> active = retainerRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(r -> "ACTIVE".equals(CreRetainerRules.state(r.getEndDate(), today))).toList();
        BigDecimal fees = active.stream().map(CreRetainer::getMonthlyFee).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<UUID, Set<LocalDate>> billed = periodRepo.findByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(CreRetainerPeriod::getRetainerId, Collectors.mapping(CreRetainerPeriod::getPeriod, Collectors.toCollection(HashSet::new))));
        long toInvoice = 0;
        // An ended retainer can still have finished months nobody has invoiced, so every retainer is checked, not only the active ones.
        for (CreRetainer r : retainerRepo.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            toInvoice += CreRetainerRules.unbilled(r.getStartDate(), r.getEndDate(), today, billed.getOrDefault(r.getId(), Set.of())).size();
        }

        ProfitabilityResponse p = profitability.report(tenantId, today.minusDays(89), today, "JOB");
        List<OverviewResponse.LossJob> losses = p.rows().stream().filter(ProfitabilityResponse.Row::lossMaking)
                .sorted(java.util.Comparator.comparing(ProfitabilityResponse.Row::margin)).limit(LOSS_JOBS_SHOWN)
                .map(r -> new OverviewResponse.LossJob(UUID.fromString(r.key()), r.label(), r.revenue(), r.cost(), r.margin())).toList();
        ProfitabilityResponse.Row t = p.total();
        OverviewResponse.Last90Days last = new OverviewResponse.Last90Days(t.revenue(), t.cost(), t.margin(), t.marginPercent(), t.unratedHours(),
                t.jobsWithoutRevenue(), p.truncated(), losses);

        return new OverviewResponse(jobRepo.countByStatus(tenantId, "IN_PROGRESS") + jobRepo.countByStatus(tenantId, "IN_REVISION"),
                jobRepo.countByStatus(tenantId, "AWAITING_APPROVAL"), stale, overdue, dueSoon, scopeRepo.countByTenantIdAndStatus(tenantId, "PROPOSED"),
                active.size(), fees, toInvoice, last);
    }
}
