package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.ClaimRules.LineInput;
import za.co.handyflow.platform.projects.application.internal.ClaimRules.Totals;
import za.co.handyflow.platform.projects.domain.model.*;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.projects.dto.ClaimDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Contract lines (the schedule of values) and progress claims for a project. Claims are cumulative: each states how much of every
 * line is complete in total, and asks for the change in net value since the previous live claim. Only money maths lives in
 * {@link ClaimRules}; this class loads, checks and saves.
 */
@Service
@RequiredArgsConstructor
public class ProjectClaimService {

    private final ProjectRepository projects;
    private final ProjectActivityService activity;
    private final ProjectContractLineRepository lines;
    private final ProjectClaimRepository claims;
    private final ProjectClaimLineRepository claimLines;
    private final ChangeOrderRepository changeOrders;

    // ── Contract lines ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ContractLineResponse> contractLines(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        return lines.findByProject(tenant.getValue(), projectId).stream()
                .map(l -> ContractLineResponse.of(l, claimLines.highestClaimed(l.getId()))).toList();
    }

    /**
     * Reads a bill of quantities (see {@link BoqRules}) and, when {@code commit} is set and it read cleanly, adds each row as a contract line
     * after the existing ones. Nothing is added if any row has a problem, so a half-read file never lands.
     */
    @Transactional
    public BoqImportResult importBoq(TenantId tenant, UUID projectId, BoqImportRequest req) {
        requireProject(tenant, projectId);
        BoqRules.Result r = BoqRules.parse(req.text());
        BigDecimal total = ClaimRules.money(r.rows().stream().map(BoqRules.Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
        List<BoqRowView> view = r.rows().stream().map(x -> new BoqRowView(x.sourceLine(), x.description(), x.amount())).toList();
        boolean ok = r.problems().isEmpty() && !r.rows().isEmpty();
        if (req.commit() && ok) {
            int next = lines.maxLineNumber(projectId);
            for (BoqRules.Row row : r.rows()) lines.save(ProjectContractLine.create(tenant.getValue(), projectId, ++next, row.description(), row.amount(), null));
        }
        return new BoqImportResult(view, r.problems(), r.skippedHeadings(), total, req.commit() && ok);
    }

    @Transactional
    public ContractLineResponse addLine(TenantId tenant, UUID projectId, ContractLineRequest req) {
        requireProject(tenant, projectId);
        requireAmount(req.amount());
        ProjectContractLine l = lines.save(ProjectContractLine.create(tenant.getValue(), projectId, lines.maxLineNumber(projectId) + 1,
                req.description().trim(), ClaimRules.money(req.amount()), null));
        return ContractLineResponse.of(l, BigDecimal.ZERO);
    }

    @Transactional
    public ContractLineResponse updateLine(TenantId tenant, UUID projectId, UUID lineId, ContractLineRequest req) {
        requireProject(tenant, projectId);
        ProjectContractLine l = ownLine(tenant, projectId, lineId);
        requireAmount(req.amount());
        BigDecimal claimed = claimLines.highestClaimed(lineId);
        String problem = ClaimRules.reduceProblem(req.amount(), claimed);
        if (problem != null) throw bad(problem, "LINE_ALREADY_CLAIMED");
        l.change(req.description().trim(), ClaimRules.money(req.amount()));
        lines.save(l);
        return ContractLineResponse.of(l, claimed);
    }

    @Transactional
    public void deleteLine(TenantId tenant, UUID projectId, UUID lineId) {
        requireProject(tenant, projectId);
        ProjectContractLine l = ownLine(tenant, projectId, lineId);
        if (claimLines.anyForLine(lineId)) throw bad("A claim already refers to this line, so it cannot be removed", "LINE_IN_USE");
        lines.delete(l);
    }

    /** One line, "Contract works", for the project's contract value; for small jobs that are claimed as a single percentage. */
    @Transactional
    public List<ContractLineResponse> quickStart(TenantId tenant, UUID projectId) {
        Project p = requireProject(tenant, projectId);
        if (!lines.findByProject(tenant.getValue(), projectId).isEmpty()) throw bad("This project already has contract lines", "LINES_EXIST");
        if (p.getContractValue() == null || p.getContractValue().signum() <= 0)
            throw bad("Set the project's contract value first, or add the lines yourself", "NO_CONTRACT_VALUE");
        lines.save(ProjectContractLine.create(tenant.getValue(), projectId, 1, "Contract works", ClaimRules.money(p.getContractValue()), null));
        return contractLines(tenant, projectId);
    }

    /** Adds each approved change order that has a price and is not on the list yet, as a line at its price. */
    @Transactional
    public List<ContractLineResponse> addVariations(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        Set<UUID> have = new HashSet<>();
        lines.findByProject(tenant.getValue(), projectId).forEach(l -> { if (l.getChangeOrderId() != null) have.add(l.getChangeOrderId()); });
        int next = lines.maxLineNumber(projectId);
        for (ChangeOrder co : changeOrders.findByProject(projectId).stream()
                .sorted(Comparator.comparing(ChangeOrder::getCreatedAt)).toList()) {
            if (!"APPROVED".equals(co.getStatus()) || have.contains(co.getId())) continue;
            BigDecimal price = co.effectivePrice();
            if (price == null || price.signum() <= 0) continue;   // an omission (negative) is not claimed
            lines.save(ProjectContractLine.create(tenant.getValue(), projectId, ++next,
                    "Variation " + co.getChangeNumber() + " — " + co.getTitle(), ClaimRules.money(price), co.getId()));
        }
        return contractLines(tenant, projectId);
    }

    // ── Claims ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ClaimResponse> claims(TenantId tenant, UUID projectId) {
        requireProject(tenant, projectId);
        return claims.findByProject(tenant.getValue(), projectId).stream().map(ClaimResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public ClaimDetail detail(TenantId tenant, UUID projectId, UUID claimId) {
        requireProject(tenant, projectId);
        return detailOf(tenant, ownClaim(tenant, projectId, claimId));
    }

    @Transactional
    public ClaimDetail create(TenantId tenant, UUID projectId, CreateClaimRequest req, UUID by, String byName) {
        Project p = requireProject(tenant, projectId);
        List<ProjectContractLine> cl = lines.findByProject(tenant.getValue(), projectId);
        if (cl.isEmpty()) throw bad("Add the contract lines first", "NO_CONTRACT_LINES");
        List<ProjectClaim> live = liveClaims(tenant, projectId);
        if (live.stream().anyMatch(ProjectClaim::isDraft)) throw bad("There is already a draft claim: finish or cancel it first", "DRAFT_EXISTS");
        BigDecimal pct = req.retentionPct() != null ? req.retentionPct() : p.getRetentionPct();
        String rp = ClaimRules.retentionProblem(pct);
        if (rp != null) throw bad(rp, "RETENTION_INVALID");
        Map<UUID, BigDecimal> previous = live.isEmpty() ? Map.of() : cumulativeByLine(live.get(0).getId());
        ProjectClaim c = claims.save(ProjectClaim.create(tenant.getValue(), projectId, claims.maxClaimNumber(projectId) + 1, req.periodEnd(), pct, by, byName));
        for (ProjectContractLine l : cl)
            claimLines.save(ProjectClaimLine.create(tenant.getValue(), c.getId(), l.getId(), previous.getOrDefault(l.getId(), BigDecimal.ZERO)));
        recompute(tenant, c);
        activity.note(tenant.getValue(), projectId, "CLAIM_STARTED", "Progress claim " + c.getClaimNumber() + " started");
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail update(TenantId tenant, UUID projectId, UUID claimId, UpdateClaimRequest req) {
        requireProject(tenant, projectId);
        ProjectClaim c = ownClaim(tenant, projectId, claimId);
        if (!c.isDraft()) throw bad("Only a draft claim can be changed", "CLAIM_NOT_DRAFT");
        String rp = ClaimRules.retentionProblem(req.retentionPct());
        if (rp != null) throw bad(rp, "RETENTION_INVALID");
        c.edit(req.periodEnd(), req.retentionPct(), req.notes());
        if (req.lines() != null) {
            Map<UUID, ProjectClaimLine> byLine = new HashMap<>();
            claimLines.findByClaim(c.getId()).forEach(l -> byLine.put(l.getContractLineId(), l));
            Set<UUID> valid = new HashSet<>();
            lines.findByProject(tenant.getValue(), projectId).forEach(l -> valid.add(l.getId()));
            for (ClaimLineInput in : req.lines()) {
                if (!valid.contains(in.contractLineId())) throw bad("A line does not belong to this project", "LINE_NOT_ON_PROJECT");
                ProjectClaimLine cl = byLine.get(in.contractLineId());
                if (cl == null) { cl = claimLines.save(ProjectClaimLine.create(tenant.getValue(), c.getId(), in.contractLineId(), BigDecimal.ZERO)); }
                cl.set(ClaimRules.money(in.cumulativeAmount()));
                claimLines.save(cl);
            }
            List<String> problems = ClaimRules.lineProblems(inputsFor(tenant, c));
            if (!problems.isEmpty()) throw bad(String.join("; ", problems), "CLAIM_LINES_INVALID");
        }
        recompute(tenant, c);
        return detailOf(tenant, c);
    }

    @Transactional
    public ClaimDetail submit(TenantId tenant, UUID projectId, UUID claimId) {
        requireProject(tenant, projectId);
        ProjectClaim c = ownClaim(tenant, projectId, claimId);
        List<String> problems = ClaimRules.lineProblems(inputsFor(tenant, c));
        if (!problems.isEmpty()) throw bad(String.join("; ", problems), "CLAIM_LINES_INVALID");
        Totals t = recompute(tenant, c);
        String why = ClaimRules.submitProblem(c.getStatus(), t);
        if (why != null) throw bad(why, "CANNOT_SUBMIT");
        c.submit();
        claims.save(c);
        activity.note(tenant.getValue(), projectId, "CLAIM_SUBMITTED", "Progress claim " + c.getClaimNumber() + " submitted to the client");
        return detailOf(tenant, c);
    }

    /** Only the latest live claim can be cancelled, so each claim's "previous" never changes under it. */
    @Transactional
    public ClaimDetail cancel(TenantId tenant, UUID projectId, UUID claimId) {
        requireProject(tenant, projectId);
        ProjectClaim c = ownClaim(tenant, projectId, claimId);
        List<ProjectClaim> live = liveClaims(tenant, projectId);
        if (live.isEmpty() || !live.get(0).getId().equals(c.getId()))
            throw bad("Only the latest claim can be cancelled", "NOT_LATEST_CLAIM");
        c.cancel();
        claims.save(c);
        activity.note(tenant.getValue(), projectId, "CLAIM_CANCELLED", "Progress claim " + c.getClaimNumber() + " cancelled");
        return detailOf(tenant, c);
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    /** The claim's own lines joined to their contract line and to the previous live claim. */
    private List<LineInput> inputsFor(TenantId tenant, ProjectClaim c) {
        Map<UUID, BigDecimal> cum = cumulativeByLine(c.getId());
        Map<UUID, BigDecimal> prev = previousCumulative(tenant, c);
        List<LineInput> out = new ArrayList<>();
        for (ProjectContractLine l : lines.findByProject(tenant.getValue(), c.getProjectId())) {
            BigDecimal p = prev.getOrDefault(l.getId(), BigDecimal.ZERO);
            out.add(new LineInput(l.getId(), l.getLineNumber(), l.getAmount(), p, cum.getOrDefault(l.getId(), p)));
        }
        return out;
    }

    private Totals recompute(TenantId tenant, ProjectClaim c) {
        Totals t = ClaimRules.compute(inputsFor(tenant, c), c.getRetentionPct(), previousNet(tenant, c));
        c.saveTotals(t);
        claims.save(c);
        return t;
    }

    private ClaimDetail detailOf(TenantId tenant, ProjectClaim c) {
        Map<UUID, BigDecimal> prev = previousCumulative(tenant, c);
        Map<UUID, BigDecimal> cum = cumulativeByLine(c.getId());
        List<ClaimLineView> views = new ArrayList<>();
        for (ProjectContractLine l : lines.findByProject(tenant.getValue(), c.getProjectId())) {
            BigDecimal p = ClaimRules.money(prev.getOrDefault(l.getId(), BigDecimal.ZERO));
            BigDecimal v = ClaimRules.money(cum.getOrDefault(l.getId(), p));
            BigDecimal pct = l.getAmount().signum() == 0 ? BigDecimal.ZERO
                    : v.multiply(new BigDecimal("100")).divide(l.getAmount(), 1, RoundingMode.HALF_UP);
            views.add(new ClaimLineView(l.getId(), l.getLineNumber(), l.getDescription(), l.getAmount(), p, v, ClaimRules.money(v.subtract(p)), pct));
        }
        return new ClaimDetail(ClaimResponse.of(c), views);
    }

    /** Live (not cancelled) claims, newest first. */
    private List<ProjectClaim> liveClaims(TenantId tenant, UUID projectId) {
        return claims.findByProject(tenant.getValue(), projectId).stream().filter(c -> !"CANCELLED".equals(c.getStatus())).toList();
    }

    private Optional<ProjectClaim> previousClaim(TenantId tenant, ProjectClaim c) {
        return liveClaims(tenant, c.getProjectId()).stream().filter(o -> o.getClaimNumber() < c.getClaimNumber()).findFirst();
    }

    private Map<UUID, BigDecimal> previousCumulative(TenantId tenant, ProjectClaim c) {
        return previousClaim(tenant, c).map(p -> cumulativeByLine(p.getId())).orElse(Map.of());
    }

    private BigDecimal previousNet(TenantId tenant, ProjectClaim c) {
        return previousClaim(tenant, c).map(ProjectClaim::getNetToDate).orElse(BigDecimal.ZERO);
    }

    private Map<UUID, BigDecimal> cumulativeByLine(UUID claimId) {
        Map<UUID, BigDecimal> m = new HashMap<>();
        claimLines.findByClaim(claimId).forEach(l -> m.put(l.getContractLineId(), l.getCumulativeAmount()));
        return m;
    }

    private Project requireProject(TenantId tenant, UUID projectId) {
        return projects.findByTenantAndId(tenant.getValue(), projectId)
                .orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private ProjectContractLine ownLine(TenantId tenant, UUID projectId, UUID lineId) {
        return lines.findByTenantAndId(tenant.getValue(), lineId).filter(l -> projectId.equals(l.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("Contract line not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private ProjectClaim ownClaim(TenantId tenant, UUID projectId, UUID claimId) {
        return claims.findByTenantAndId(tenant.getValue(), claimId).filter(c -> projectId.equals(c.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("Claim not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private static void requireAmount(BigDecimal a) {
        if (a == null || a.signum() < 0) throw bad("The amount cannot be below zero", "AMOUNT_INVALID");
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }
}
