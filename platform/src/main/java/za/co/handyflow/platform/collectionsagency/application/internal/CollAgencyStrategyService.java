package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules.Decision;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules.Step;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStrategyRules.Strategy;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Agency strategies: written by an administrator, applied as SUGGESTIONS. A collector sees the next step for each open account and marks it done.
 * Nothing is sent to a debtor, no task is created and no account is changed. Days are counted from the placement date.
 */
@Service
@RequiredArgsConstructor
public class CollAgencyStrategyService {

    static final int MAX_ROWS = 500;

    private final JdbcTemplate jdbc;

    public record StepBody(Integer afterDays, String action, String instruction) {}
    public record Body(String name, String description, Integer priority, BigDecimal minBalance, BigDecimal maxBalance, Integer minDays, Integer maxDays, Integer quietDays, List<StepBody> steps) {}
    public record StepView(UUID id, int afterDays, String action, String instruction) {}
    public record StrategyView(UUID id, String name, String description, int priority, BigDecimal minBalance, BigDecimal maxBalance, Integer minDays, Integer maxDays, int quietDays, boolean active, List<StepView> steps) {}
    public record Suggestion(UUID accountId, UUID clientId, String debtorName, String accountReference, BigDecimal balance, long daysSincePlaced, UUID collectorId,
                             UUID strategyId, String strategyName, String decision, UUID stepId, Integer stepDay, String action, String title, String reason) {}
    public record Overview(List<Suggestion> rows, int total, boolean truncated, boolean mine, boolean hasCollectorProfile) {}

    // ── Definitions ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<StrategyView> list(TenantId tenantId) {
        List<StrategyView> out = new ArrayList<>();
        jdbc.query("SELECT id, name, description, priority, min_balance, max_balance, min_days, max_days, quiet_days, active FROM collagency_strategies WHERE tenant_id = ? ORDER BY priority, name", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            out.add(new StrategyView(id, rs.getString(2), rs.getString(3), rs.getInt(4), rs.getBigDecimal(5), rs.getBigDecimal(6), (Integer) rs.getObject(7), (Integer) rs.getObject(8), rs.getInt(9), rs.getBoolean(10), steps(tenantId, id)));
        }, tenantId.getValue());
        return out;
    }

    @Transactional
    public StrategyView create(TenantId tenantId, Body b, UUID by) {
        validate(b);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_strategies (id, tenant_id, name, description, priority, min_balance, max_balance, min_days, max_days, quiet_days, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), b.name().trim(), blank(b.description()), b.priority(), b.minBalance(), b.maxBalance(), b.minDays(), b.maxDays(), b.quietDays(), by);
        for (StepBody s : b.steps()) insertStep(tenantId, id, s);
        return get(tenantId, id);
    }

    /** Changes the strategy. A step on the same day keeps its id (so what was already done on accounts still counts); steps on days no longer listed are removed. */
    @Transactional
    public StrategyView update(TenantId tenantId, UUID id, Body b) {
        get(tenantId, id);
        validate(b);
        jdbc.update("UPDATE collagency_strategies SET name = ?, description = ?, priority = ?, min_balance = ?, max_balance = ?, min_days = ?, max_days = ?, quiet_days = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                b.name().trim(), blank(b.description()), b.priority(), b.minBalance(), b.maxBalance(), b.minDays(), b.maxDays(), b.quietDays(), tenantId.getValue(), id);
        Set<Integer> keep = new HashSet<>();
        for (StepBody s : b.steps()) {
            keep.add(s.afterDays());
            int n = jdbc.update("UPDATE collagency_strategy_steps SET action = ?, instruction = ? WHERE strategy_id = ? AND after_days = ?", s.action(), blank(s.instruction()), id, s.afterDays());
            if (n == 0) insertStep(tenantId, id, s);
        }
        for (StepView old : steps(tenantId, id)) if (!keep.contains(old.afterDays())) jdbc.update("DELETE FROM collagency_strategy_steps WHERE id = ?", old.id());
        return get(tenantId, id);
    }

    @Transactional
    public StrategyView setActive(TenantId tenantId, UUID id, boolean active) {
        get(tenantId, id);
        jdbc.update("UPDATE collagency_strategies SET active = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", active, tenantId.getValue(), id);
        return get(tenantId, id);
    }

    @Transactional(readOnly = true)
    public StrategyView get(TenantId tenantId, UUID id) {
        return list(tenantId).stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("CollAgencyStrategy", id.toString()));
    }

    // ── Suggestions ───────────────────────────────────────────────────────────

    /** @param mine true: only accounts assigned to the collector profile of {@code userId}. */
    @Transactional(readOnly = true)
    public Overview suggestions(TenantId tenantId, UUID userId, boolean mine, LocalDate today) {
        List<Strategy> active = activeRules(tenantId);
        if (active.isEmpty()) return new Overview(List.of(), 0, false, mine, true);
        UUID collector = null;
        if (mine) {
            List<UUID> ids = jdbc.query("SELECT id FROM collagency_collectors WHERE tenant_id = ? AND user_id = ? AND deleted_at IS NULL AND active = TRUE", (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), userId);
            if (ids.isEmpty()) return new Overview(List.of(), 0, false, true, false);
            collector = ids.get(0);
        }
        UUID c = collector;
        List<CollAgencyWorkRules.Account> accounts = jdbc.query(CollAgencyWorkService.SQL, (rs, i) -> account(rs), tenantId.getValue(), c, c);
        Map<UUID, Set<UUID>> handled = handled(tenantId);
        List<Suggestion> rows = new ArrayList<>();
        for (CollAgencyWorkRules.Account a : accounts) rows.add(suggest(a, active, handled.getOrDefault(a.id(), Set.of()), today));
        // Suggestions first, then the rest, so the useful lines are at the top.
        rows.sort(Comparator.comparingInt((Suggestion s) -> "SUGGEST".equals(s.decision()) ? 0 : 1).thenComparing(Suggestion::debtorName, String.CASE_INSENSITIVE_ORDER));
        return new Overview(rows.stream().limit(MAX_ROWS).toList(), rows.size(), rows.size() > MAX_ROWS, mine, true);
    }

    /** Marks the suggested step done on an account. Refused if it is no longer the step to do; earlier due steps are recorded as passed over. */
    @Transactional
    public void markDone(TenantId tenantId, UUID accountId, UUID stepId, UUID by, LocalDate today) {
        if (by == null) throw new HandyFlowException("Could not tell who is recording this.", HttpStatus.UNAUTHORIZED, "NO_ACTOR");
        List<Strategy> active = activeRules(tenantId);
        List<CollAgencyWorkRules.Account> rows = jdbc.query(CollAgencyWorkService.SQL + " AND a.id = ?", (rs, i) -> account(rs), tenantId.getValue(), null, null, accountId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("CollAgencyDebtorAccount", accountId.toString());
        CollAgencyWorkRules.Account a = rows.get(0);
        long days = CollAgencyStrategyRules.daysSincePlaced(a.placedDate(), today);
        Strategy s = CollAgencyStrategyRules.pick(active, a.balance(), days);
        Decision d = s == null ? null : CollAgencyStrategyRules.decide(s.steps(), days, handled(tenantId).getOrDefault(accountId, Set.of()));
        if (d == null || d.suggest() == null || !d.suggest().id().equals(stepId)) {
            throw new HandyFlowException("That is no longer the next step for this account. Refresh the list.", HttpStatus.CONFLICT, "STEP_NOT_CURRENT");
        }
        jdbc.update("INSERT INTO collagency_strategy_done (id, tenant_id, debtor_account_id, strategy_id, step_id, outcome, done_by) VALUES (?, ?, ?, ?, ?, 'DONE', ?) ON CONFLICT (debtor_account_id, step_id) DO NOTHING",
                UUID.randomUUID(), tenantId.getValue(), accountId, s.id(), stepId, by);
        for (Step late : d.passedOver()) {
            jdbc.update("INSERT INTO collagency_strategy_done (id, tenant_id, debtor_account_id, strategy_id, step_id, outcome, done_by) VALUES (?, ?, ?, ?, ?, 'SKIPPED_LATE', ?) ON CONFLICT (debtor_account_id, step_id) DO NOTHING",
                    UUID.randomUUID(), tenantId.getValue(), accountId, s.id(), late.id(), by);
        }
    }

    private Suggestion suggest(CollAgencyWorkRules.Account a, List<Strategy> active, Set<UUID> handled, LocalDate today) {
        long days = CollAgencyStrategyRules.daysSincePlaced(a.placedDate(), today);
        Strategy s = CollAgencyStrategyRules.pick(active, a.balance(), days);
        if (s == null) return row(a, days, null, "NONE", null, "No strategy fits this balance and age.");
        boolean paidSincePromise = a.lastReceiptDate() != null && a.promiseContactDate() != null && !a.lastReceiptDate().isBefore(a.promiseContactDate());
        String why = CollAgencyStrategyRules.skipReason(a.disputeRaisedDate() != null, a.promisedDate(), paidSincePromise, a.lastContactDate(), s.quietDays(), today);
        if (why != null) return row(a, days, s, "SKIP", null, why);
        Decision d = CollAgencyStrategyRules.decide(s.steps(), days, handled);
        if (d.suggest() == null) return row(a, days, s, "WAIT", null, "No step is due yet, or all due steps are done.");
        return row(a, days, s, "SUGGEST", d.suggest(), null);
    }

    private Suggestion row(CollAgencyWorkRules.Account a, long days, Strategy s, String decision, Step step, String reason) {
        return new Suggestion(a.id(), a.clientId(), a.debtorName(), a.accountReference(), a.balance(), days, a.collectorId(), s == null ? null : s.id(), s == null ? null : s.name(), decision,
                step == null ? null : step.id(), step == null ? null : step.afterDays(), step == null ? null : step.action(), step == null ? null : CollAgencyStrategyRules.title(step, a.debtorName(), days), reason);
    }

    private static CollAgencyWorkRules.Account account(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Date placed = rs.getDate(7), lastContact = rs.getDate(9), promiseContact = rs.getDate(10), promised = rs.getDate(11), receipt = rs.getDate(13), dispute = rs.getDate(14);
        return new CollAgencyWorkRules.Account(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                placed == null ? null : placed.toLocalDate(), lastContact == null ? null : lastContact.toLocalDate(), promiseContact == null ? null : promiseContact.toLocalDate(),
                promised == null ? null : promised.toLocalDate(), rs.getBigDecimal(12), receipt == null ? null : receipt.toLocalDate(), dispute == null ? null : dispute.toLocalDate(), rs.getObject(8, UUID.class));
    }

    List<Strategy> activeRules(TenantId tenantId) {
        List<Strategy> out = new ArrayList<>();
        for (StrategyView v : list(tenantId)) {
            if (!v.active()) continue;
            out.add(new Strategy(v.id(), v.name(), v.priority(), v.minBalance(), v.maxBalance(), v.minDays(), v.maxDays(), v.quietDays(),
                    v.steps().stream().map(x -> new Step(x.id(), x.afterDays(), x.action(), x.instruction())).toList()));
        }
        return out;
    }

    private Map<UUID, Set<UUID>> handled(TenantId tenantId) {
        Map<UUID, Set<UUID>> m = new HashMap<>();
        jdbc.query("SELECT debtor_account_id, step_id FROM collagency_strategy_done WHERE tenant_id = ?", rs -> { m.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class)); }, tenantId.getValue());
        return m;
    }

    private List<StepView> steps(TenantId tenantId, UUID strategyId) {
        return jdbc.query("SELECT id, after_days, action, instruction FROM collagency_strategy_steps WHERE strategy_id = ? AND tenant_id = ? ORDER BY after_days",
                (rs, i) -> new StepView(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4)), strategyId, tenantId.getValue());
    }

    private void insertStep(TenantId tenantId, UUID strategyId, StepBody s) {
        jdbc.update("INSERT INTO collagency_strategy_steps (id, strategy_id, tenant_id, after_days, action, instruction) VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), strategyId, tenantId.getValue(), s.afterDays(), s.action(), blank(s.instruction()));
    }

    private void validate(Body b) {
        if (b == null || b.priority() == null || b.quietDays() == null || b.steps() == null || b.steps().stream().anyMatch(s -> s.afterDays() == null)) {
            throw new HandyFlowException("Give the strategy a name, an order, the days to wait after contact, and a day for every step.", HttpStatus.BAD_REQUEST, "STRATEGY_INVALID");
        }
        String p = CollAgencyStrategyRules.problem(b.name(), b.priority(), b.minBalance(), b.maxBalance(), b.minDays(), b.maxDays(), b.quietDays(),
                b.steps().stream().map(s -> new Step(null, s.afterDays(), s.action(), s.instruction())).toList());
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "STRATEGY_INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
