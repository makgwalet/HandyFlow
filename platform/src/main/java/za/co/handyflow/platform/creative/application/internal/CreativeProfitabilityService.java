package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerEntryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobCostRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.creative.dto.ProfitabilityResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What jobs earned and cost, by client, job type or job. Revenue is the quote plus approved scope changes; cost is time at its rate, other costs and approved freelancer cost. */
@Service
@RequiredArgsConstructor
public class CreativeProfitabilityService {

    static final int JOB_LIMIT = 2000;
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final CreJobRepository jobRepo;
    private final CreTimeEntryRepository timeRepo;
    private final CreJobCostRepository costRepo;
    private final CreScopeChangeRepository scopeRepo;
    private final CreFreelancerEntryRepository freelancerRepo;

    @Transactional(readOnly = true)
    public ProfitabilityResponse report(TenantId tenantId, LocalDate from, LocalDate to, String groupBy) {
        LocalDate end = to != null ? to : LocalDate.now(SAST);
        LocalDate start = from != null ? from : end.minusMonths(12);
        if (start.isAfter(end)) {
            throw new HandyFlowException("The start date must not be after the end date.", HttpStatus.BAD_REQUEST, "CREATIVE_REPORT_RANGE");
        }
        if (start.plusYears(5).isBefore(end)) {
            throw new HandyFlowException("A report can cover at most 5 years.", HttpStatus.BAD_REQUEST, "CREATIVE_REPORT_RANGE");
        }
        CreProfitRules.GroupBy by = CreProfitRules.parse(groupBy);
        if (by == null) {
            throw new HandyFlowException("Group by CLIENT, TYPE or JOB.", HttpStatus.BAD_REQUEST, "CREATIVE_REPORT_GROUP");
        }

        List<CreJob> jobs = jobRepo.findForReport(tenantId, start.atStartOfDay(SAST).toInstant(), end.plusDays(1).atStartOfDay(SAST).toInstant(), PageRequest.of(0, JOB_LIMIT));
        Map<UUID, Object[]> time = byJob(timeRepo.sumsByJob(tenantId));
        Map<UUID, Object[]> other = byJob(costRepo.sumsByJob(tenantId));
        Map<UUID, Object[]> scope = byJob(scopeRepo.approvedByJob(tenantId));
        Map<UUID, Object[]> freelancer = byJob(freelancerRepo.approvedCostByJob(tenantId));

        List<CreProfitRules.JobFacts> facts = jobs.stream().<CreProfitRules.JobFacts>map(j -> {
            Object[] t = time.get(j.getId());
            BigDecimal approved = scope.containsKey(j.getId()) ? num(scope.get(j.getId())[1]) : BigDecimal.ZERO;
            return new CreProfitRules.JobFacts(j.getId(), j.getTitle(), j.getCustomerId(), j.getClientName(), j.getJobType(),
                    CreScopeRules.revenue(j.getQuotedAmount(), approved),
                    t == null ? BigDecimal.ZERO : num(t[1]), t == null ? BigDecimal.ZERO : num(t[3]), t == null ? BigDecimal.ZERO : num(t[2]),
                    other.containsKey(j.getId()) ? num(other.get(j.getId())[1]) : BigDecimal.ZERO,
                    freelancer.containsKey(j.getId()) ? num(freelancer.get(j.getId())[1]) : BigDecimal.ZERO);
        }).toList();

        return new ProfitabilityResponse(start, end, by.name(), jobs.size() >= JOB_LIMIT, view(CreProfitRules.total(facts)),
                CreProfitRules.group(facts, by).stream().map(CreativeProfitabilityService::view).toList());
    }

    private static Map<UUID, Object[]> byJob(List<Object[]> rows) {
        Map<UUID, Object[]> map = new HashMap<>();
        for (Object[] r : rows) map.put((UUID) r[0], r);
        return map;
    }

    private static BigDecimal num(Object o) {
        if (o == null) return BigDecimal.ZERO;
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }

    private static ProfitabilityResponse.Row view(CreProfitRules.Row r) {
        return new ProfitabilityResponse.Row(r.key(), r.label(), r.jobs(), r.jobsWithoutRevenue(), r.revenue(), r.cost(), r.margin(), r.marginPercent(),
                r.hours(), r.unratedHours(), r.lossMaking(), r.freelancerCost());
    }
}
