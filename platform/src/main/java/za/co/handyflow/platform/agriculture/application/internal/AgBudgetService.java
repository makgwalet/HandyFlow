package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.CategoryRow;
import za.co.handyflow.platform.agriculture.application.internal.AgBudgetCompare.EnterpriseRow;
import za.co.handyflow.platform.agriculture.domain.model.AgBudget;
import za.co.handyflow.platform.agriculture.domain.model.AgBudgetLine;
import za.co.handyflow.platform.agriculture.domain.model.AgCropCycle;
import za.co.handyflow.platform.agriculture.domain.model.AgEnterprise;
import za.co.handyflow.platform.agriculture.domain.model.AgSeason;
import za.co.handyflow.platform.agriculture.domain.repository.AgBudgetLineRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgBudgetRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgCropCycleRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgEnterpriseRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgSeasonRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules.Action;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.CategoryResult;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.Detail;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.EnterpriseResult;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.LineIn;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.LineOut;
import za.co.handyflow.platform.agriculture.dto.BudgetDtos.Summary;
import za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.ProfitabilityResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Season budgets: money planned per enterprise and category for one season of one farm, compared with what actually happened.
 * Rules: {@link AgBudgetRules}; the comparison: {@link AgBudgetCompare}. The actuals are the farm's season Profitability report, so a budget
 * actual is always the same number as the Profitability screen. They are computed each time and never stored.
 * The farm is checked by the Agriculture farm-access guard from the URL. See docs/agriculture/AGRICULTURE-BUDGETS-2026-12-26.md.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgBudgetService {

    public static final String ENTITY_TYPE = "AgBudget";
    public static final String MANAGE_PERMISSION = "AGRICULTURE_BUDGET_MANAGE";
    private static final int UNIT_LIMIT = 1000;

    /** Who is asking. */
    public record Caller(UUID id, String name) {}

    private final AgBudgetRepository budgets;
    private final AgBudgetLineRepository lines;
    private final AgSeasonRepository seasons;
    private final AgEnterpriseRepository enterprises;
    private final AgCropCycleRepository cropCycles;
    private final AgReferenceChecker references;
    private final AgProfitabilityService profitability;
    private final AgPeriodActualsService periodActuals;
    private final SeparationOfDutiesChecker separation;

    // ── reading ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId tenantId, UUID farmId) {
        references.requireActiveFarm(tenantId, farmId);
        Map<UUID, String> seasonNames = new HashMap<>();
        List<Summary> out = new ArrayList<>();
        for (AgBudget b : budgets.findForFarm(tenantId, farmId)) {
            out.add(summary(tenantId, b, seasonNames));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Detail get(TenantId tenantId, UUID id) {
        return detail(tenantId, find(tenantId, id));
    }

    // ── changing ─────────────────────────────────────────────────────────

    @Transactional
    public Detail create(TenantId tenantId, Caller caller, UUID farmId, BudgetDtos.Create req) {
        references.requireActiveFarm(tenantId, farmId);
        String kind = AgBudgetRules.kindOf(req.seasonId(), req.periodStart(), req.periodEnd());
        AgBudget b;
        if (AgBudgetRules.PERIOD_KIND.equals(kind)) {
            if (budgets.findForPeriodWithStatus(tenantId, farmId, req.periodStart(), req.periodEnd(), AgBudgetRules.DRAFT).isPresent())
                throw new IllegalStateException("This date range already has a draft budget. Open it to carry on.");
            if (budgets.findForPeriodWithStatus(tenantId, farmId, req.periodStart(), req.periodEnd(), AgBudgetRules.APPROVED).isPresent())
                throw new IllegalStateException("This date range already has an approved budget. Revise it to make a new draft.");
            b = AgBudget.createPeriod(tenantId, farmId, req.periodStart(), req.periodEnd(), req.name(), req.notes(),
                    budgets.maxPeriodRevision(tenantId, farmId, req.periodStart(), req.periodEnd()) + 1, caller.id(), caller.name());
        } else {
            requireSeasonOfFarm(tenantId, farmId, req.seasonId());
            if (budgets.findForSeasonWithStatus(tenantId, req.seasonId(), AgBudgetRules.DRAFT).isPresent())
                throw new IllegalStateException("This season already has a draft budget. Open it to carry on.");
            if (budgets.findForSeasonWithStatus(tenantId, req.seasonId(), AgBudgetRules.APPROVED).isPresent())
                throw new IllegalStateException("This season already has an approved budget. Revise it to make a new draft.");
            b = AgBudget.create(tenantId, farmId, req.seasonId(), req.name(), req.notes(),
                    budgets.maxRevision(tenantId, req.seasonId()) + 1, caller.id(), caller.name());
        }
        budgets.save(b);
        log.info("Budget created id={} farm={} kind={} tenant={}", b.getId(), farmId, kind, tenantId.getValue());
        return detail(tenantId, b);
    }

    @Transactional
    public Detail saveLines(TenantId tenantId, Caller caller, UUID id, BudgetDtos.SaveLines req) {
        AgBudget b = find(tenantId, id);
        AgBudgetRules.require(b.getStatus(), Action.EDIT_LINES);
        AgBudgetRules.requireLineCount(req.lines().size());
        Set<UUID> farmEnterprises = new HashSet<>();
        for (AgEnterprise e : enterprises.findAllActiveForFarm(tenantId, b.getFarmId(), Pageable.ofSize(UNIT_LIMIT)).getContent()) farmEnterprises.add(e.getId());
        List<AgBudgetLine> fresh = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LineIn in : req.lines()) {
            if (in.enterpriseId() != null && !farmEnterprises.contains(in.enterpriseId()))
                throw new IllegalArgumentException("An enterprise on a line is not an active enterprise of this farm");
            AgBudgetLine line = AgBudgetLine.create(tenantId, b.getId(), in.enterpriseId(), in.category(), in.amount());
            if (!seen.add(in.enterpriseId() + "|" + line.getCategory()))
                throw new IllegalArgumentException("Each enterprise and category can have only one line");
            fresh.add(line);
        }
        b.linesWritten(req.name(), req.notes(), caller.id(), caller.name());
        lines.deleteForBudget(tenantId, b.getId());
        lines.saveAll(fresh);
        budgets.save(b);
        return detail(tenantId, b);
    }

    @Transactional
    public Detail approve(TenantId tenantId, Caller caller, UUID id) {
        AgBudget b = find(tenantId, id);
        AgBudgetRules.require(b.getStatus(), Action.APPROVE);
        separation.require(tenantId, MANAGE_PERMISSION, b.getPreparedBy(), caller.id(),
                "The person who wrote the budget lines cannot approve them", ENTITY_TYPE, id, "approve own budget");
        openBudget(tenantId, b, AgBudgetRules.APPROVED).ifPresent(old -> {
            old.supersede();
            budgets.saveAndFlush(old);   // the one-approved-per-season index must see this before the new approval
        });
        b.approve(caller.id(), caller.name());
        budgets.save(b);
        log.info("Budget approved id={} tenant={}", id, tenantId.getValue());
        return detail(tenantId, b);
    }

    /** Makes a new draft from an approved budget, with the same lines. The approved budget stays in force until the draft is approved. */
    @Transactional
    public Detail revise(TenantId tenantId, Caller caller, UUID id) {
        AgBudget old = find(tenantId, id);
        old.requireRevisable();
        if (openBudget(tenantId, old, AgBudgetRules.DRAFT).isPresent())
            throw new IllegalStateException(old.isPeriod() ? "This date range already has a draft budget. Open it to carry on." : "This season already has a draft budget. Open it to carry on.");
        AgBudget draft = old.isPeriod()
                ? AgBudget.createPeriod(tenantId, old.getFarmId(), old.getPeriodStart(), old.getPeriodEnd(), old.getName(), old.getNotes(),
                        budgets.maxPeriodRevision(tenantId, old.getFarmId(), old.getPeriodStart(), old.getPeriodEnd()) + 1, caller.id(), caller.name())
                : AgBudget.create(tenantId, old.getFarmId(), old.getSeasonId(), old.getName(), old.getNotes(),
                        budgets.maxRevision(tenantId, old.getSeasonId()) + 1, caller.id(), caller.name());
        budgets.save(draft);
        for (AgBudgetLine l : lines.findForBudget(tenantId, old.getId()))
            lines.save(AgBudgetLine.create(tenantId, draft.getId(), l.getEnterpriseId(), l.getCategory(), l.getAmount()));
        return detail(tenantId, draft);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        AgBudget b = find(tenantId, id);
        b.requireDeletable();
        lines.deleteForBudget(tenantId, id);
        budgets.delete(b);
        log.info("Draft budget deleted id={} tenant={}", id, tenantId.getValue());
    }

    // ── helpers ──────────────────────────────────────────────────────────

    /** The budget of the same season (or the same date range) that is in the given status, if any. */
    private java.util.Optional<AgBudget> openBudget(TenantId tenantId, AgBudget like, String status) {
        return like.isPeriod()
                ? budgets.findForPeriodWithStatus(tenantId, like.getFarmId(), like.getPeriodStart(), like.getPeriodEnd(), status)
                : budgets.findForSeasonWithStatus(tenantId, like.getSeasonId(), status);
    }

    private AgBudget find(TenantId tenantId, UUID id) {
        return budgets.findByTenantAndId(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Budget", id.toString()));
    }

    private AgSeason requireSeasonOfFarm(TenantId tenantId, UUID farmId, UUID seasonId) {
        return seasons.findActiveById(tenantId, seasonId).filter(s -> farmId.equals(s.getFarmId()))
                .orElseThrow(() -> new ResourceNotFoundException("Season", seasonId.toString()));
    }

    private Summary summary(TenantId tenantId, AgBudget b, Map<UUID, String> seasonNames) {
        String seasonName = b.getSeasonId() == null ? null : seasonNames.computeIfAbsent(b.getSeasonId(),
                s -> seasons.findActiveById(tenantId, s).map(AgSeason::getName).orElse(null));
        return new Summary(b.getId(), b.getFarmId(), b.getKind(), b.getSeasonId(), seasonName, b.getPeriodStart(), b.getPeriodEnd(), b.getName(), b.getRevision(), b.getStatus(),
                b.getPreparedBy(), b.getPreparedByName(), b.getApprovedByName(), b.getApprovedAt(), b.getUpdatedAt());
    }

    private Detail detail(TenantId tenantId, AgBudget b) {
        List<AgBudgetLine> stored = lines.findForBudget(tenantId, b.getId());
        List<LineOut> out = new ArrayList<>();
        List<AgBudgetCompare.Line> forCompare = new ArrayList<>();
        for (AgBudgetLine l : stored) {
            out.add(new LineOut(l.getEnterpriseId(), l.getCategory(), l.getAmount()));
            forCompare.add(new AgBudgetCompare.Line(l.getEnterpriseId(), l.getCategory(), l.getAmount()));
        }
        Map<UUID, UUID> enterpriseOfUnit = new HashMap<>();
        List<za.co.handyflow.platform.agriculture.dto.ProfitabilityDtos.UnitProfit> unitRows;
        List<String> actualNotes = new ArrayList<>();
        if (b.isPeriod()) {
            AgPeriodActualsService.Loaded loaded = periodActuals.load(tenantId, b.getFarmId(), b.getPeriodStart(), b.getPeriodEnd());
            enterpriseOfUnit.putAll(loaded.result().enterpriseOf());
            unitRows = loaded.result().units();
            actualNotes.addAll(loaded.notes());
        } else {
            for (AgCropCycle c : cropCycles.findAllActiveForSeason(tenantId, b.getSeasonId(), Pageable.ofSize(UNIT_LIMIT)).getContent())
                if (b.getFarmId().equals(c.getFarmId())) enterpriseOfUnit.put(c.getId(), c.getEnterpriseId());
            ProfitabilityResponse actual = profitability.farm(tenantId, b.getFarmId(), b.getSeasonId());
            unitRows = actual.units();
            actualNotes.addAll(actual.notes().stream().skip(1).toList());   // the profitability report's own notes (the first is its standard note, covered below)
        }
        AgBudgetCompare.Result r = AgBudgetCompare.compare(forCompare, enterpriseOfUnit, unitRows);

        Map<UUID, String> names = new HashMap<>();
        for (AgEnterprise e : enterprises.findAllActiveForFarm(tenantId, b.getFarmId(), Pageable.ofSize(UNIT_LIMIT)).getContent()) names.put(e.getId(), e.getName());
        List<EnterpriseResult> rows = new ArrayList<>();
        for (EnterpriseRow er : r.enterprises()) rows.add(result(er, er.enterpriseId() == null ? "No enterprise" : names.getOrDefault(er.enterpriseId(), "Removed enterprise")));
        List<String> notes = new ArrayList<>();
        notes.add(b.isPeriod()
                ? "Actuals are worked out each time, are not stored, and cover the farm's livestock in the date range. Crop cycles are in season budgets. Overheads, finance costs, depreciation and tax are not included."
                : "Actuals are worked out each time from the same figures as the farm's Profitability screen for this season, and are not stored. "
                + "A season covers its crop cycles only; livestock is in a date-range budget. Overheads, finance costs, depreciation and tax are not included.");
        notes.addAll(actualNotes);
        return new Detail(summary(tenantId, b, new HashMap<>()), b.getNotes(), out, rows, result(r.total(), "Whole season"), notes);
    }

    private static EnterpriseResult result(EnterpriseRow er, String name) {
        List<CategoryResult> cats = new ArrayList<>();
        for (CategoryRow c : er.categories())
            cats.add(new CategoryResult(c.category(), c.variance().budget(), c.variance().actual(), c.variance().difference(), c.variance().percent(), c.variance().state()));
        return new EnterpriseResult(er.enterpriseId(), name, cats, er.budgetCost(), er.actualCost(), er.budgetMargin(), er.actualMargin());
    }
}
