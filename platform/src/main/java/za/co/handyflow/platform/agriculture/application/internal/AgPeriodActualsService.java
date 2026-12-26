package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.AnimalIn;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.CostRow;
import za.co.handyflow.platform.agriculture.application.internal.AgPeriodActuals.GroupIn;
import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.LedgerRow;
import za.co.handyflow.platform.agriculture.application.internal.AgProfitabilityAggregator.RevenueRow;
import za.co.handyflow.platform.agriculture.domain.repository.AgAnimalRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgCostEntryRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFeedRecordRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgGroupRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgHealthEventRepository;
import za.co.handyflow.platform.agriculture.dto.SalesDtos.TargetRevenue;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reads what happened to a farm's livestock inside a date range and hands it to {@link AgPeriodActuals}, which does the arithmetic.
 * Used by period budgets. Read-only; nothing is stored.
 */
@Service
@RequiredArgsConstructor
public class AgPeriodActualsService {

    private static final int UNIT_LIMIT = 1000;

    public record Loaded(AgPeriodActuals.Result result, List<String> notes) {}

    private final AgAnimalRepository animals;
    private final AgGroupRepository groups;
    private final AgFeedRecordRepository feed;
    private final AgHealthEventRepository health;
    private final AgCostEntryRepository costEntries;
    private final AgSalesAllocationService sales;

    @Transactional(readOnly = true)
    public Loaded load(TenantId tenantId, UUID farmId, LocalDate from, LocalDate to) {
        List<String> notes = new ArrayList<>();
        var animalRows = animals.findAllActiveForFarm(tenantId, farmId, Pageable.ofSize(UNIT_LIMIT)).getContent();
        var groupRows = groups.findAllActiveForFarm(tenantId, farmId, Pageable.ofSize(UNIT_LIMIT)).getContent();
        if (animalRows.size() >= UNIT_LIMIT) notes.add("Only the first " + UNIT_LIMIT + " animals are included.");
        if (groupRows.size() >= UNIT_LIMIT) notes.add("Only the first " + UNIT_LIMIT + " groups are included.");

        List<AnimalIn> animalIn = animalRows.stream()
                .map(a -> new AnimalIn(a.getId(), a.getEnterpriseId(), a.isBreedingStock(), a.getAcquisitionDate(), a.getAcquisitionCost())).toList();
        List<GroupIn> groupIn = groupRows.stream().map(g -> new GroupIn(g.getId(), g.getEnterpriseId())).toList();

        List<LedgerRow> ledger = new ArrayList<>();
        for (Object[] r : costEntries.sumByTargetAndCategoryBetween(tenantId, farmId, from, to))
            ledger.add(new LedgerRow((String) r[0], (UUID) r[1], (String) r[2], (BigDecimal) r[3]));

        AgSalesAllocationService.PeriodRevenue sold = sales.revenueBetween(tenantId, farmId, from, to);
        List<RevenueRow> revenue = new ArrayList<>();
        for (TargetRevenue t : sold.byTarget()) revenue.add(new RevenueRow(t.targetType(), t.targetId(), t.revenue()));
        if (sold.capped()) notes.add("Revenue covers only the 1000 most recent sale allocations in this range; older ones are not included.");
        if (sold.notCounted() > 0) notes.add(sold.notCounted() + " sale allocation" + (sold.notCounted() == 1 ? " isn't" : "s aren't") + " counted (for example, the invoice was cancelled).");

        AgPeriodActuals.Result result = AgPeriodActuals.build(from, to, animalIn, groupIn, costRows(feed.sumCostBetweenForFarm(tenantId, farmId, from, to)),
                costRows(health.sumCostBetweenForFarm(tenantId, farmId, from, to)), ledger, revenue);
        if (result.leftOutCropRows() > 0)
            notes.add(result.leftOutCropRows() + " cost or sale row" + (result.leftOutCropRows() == 1 ? " is" : "s are") + " aimed at crop cycles and belongs to a season budget, so it is not counted here.");
        notes.add("A period budget covers the farm's livestock: feed, health, an animal's purchase price (breeding stock is capital and is left out), and ledger costs and sales aimed at an animal, a group or an enterprise, each counted on its own date inside the range.");
        return new Loaded(result, notes);
    }

    private static List<CostRow> costRows(List<Object[]> rows) {
        List<CostRow> out = new ArrayList<>();
        for (Object[] r : rows) out.add(new CostRow((UUID) r[0], (UUID) r[1], (BigDecimal) r[2]));
        return out;
    }
}
