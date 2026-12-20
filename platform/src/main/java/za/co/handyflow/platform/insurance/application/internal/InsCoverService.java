package za.co.handyflow.platform.insurance.application.internal;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.domain.model.CoverRules;
import za.co.handyflow.platform.insurance.domain.model.CoverRules.State;
import za.co.handyflow.platform.insurance.domain.model.CoverRules.Term;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InsurableAssetSource;
import za.co.handyflow.platform.shared.InsurableAssetSource.Asset;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Which of the business's real assets (vehicles, machines, buildings) are on a policy. It asks every module that offers an
 * {@link InsurableAssetSource} (only those the tenant actually has) and compares with the policy items that are linked to an asset.
 */
@Service
public class InsCoverService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final List<InsurableAssetSource> sources;
    private final JdbcTemplate jdbc;
    private final FeatureGuard guard;

    public InsCoverService(ObjectProvider<InsurableAssetSource> sources, JdbcTemplate jdbc, FeatureGuard guard) {
        this.sources = sources.orderedStream().toList();
        this.jdbc = jdbc;
        this.guard = guard;
    }

    private List<InsurableAssetSource> mine(TenantId t) {
        return sources.stream().filter(s -> guard.hasModuleFor(t, s.moduleKey())).toList();
    }

    private record Link(String source, UUID assetId, UUID policyId, String policyNumber, String insurer, Term term) {}

    private Map<String, List<Link>> links(TenantId t) {
        List<Link> all = jdbc.query("""
                SELECT i.asset_source, i.asset_id, p.id, p.policy_number, p.insurer_name, p.status, p.start_date, p.expiry_date
                FROM ins_policy_items i JOIN ins_policies p ON p.id = i.policy_id
                WHERE i.tenant_id = ? AND i.asset_id IS NOT NULL AND p.status IN ('ACTIVE','LAPSED','SCHEDULED')
                """,
                (rs, n) -> new Link(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
                        new Term(rs.getString(6), rs.getObject(7, LocalDate.class), rs.getObject(8, LocalDate.class))), t.getValue());
        return all.stream().collect(Collectors.groupingBy(l -> l.source() + "|" + l.assetId()));
    }

    /** The gap report: every asset, with whether it is covered today. */
    @Transactional(readOnly = true)
    public CoverGap gap(TenantId t) {
        LocalDate today = LocalDate.now(SAST);
        Map<String, List<Link>> links = links(t);
        Map<String, String> excluded = new HashMap<>();
        jdbc.query("SELECT asset_source, asset_id, reason FROM ins_asset_exclusions WHERE tenant_id = ?", rs -> { excluded.put(rs.getString(1) + "|" + rs.getObject(2, UUID.class), rs.getString(3)); }, t.getValue());
        List<GapRow> rows = new ArrayList<>();
        List<String> checked = new ArrayList<>();
        for (InsurableAssetSource s : mine(t)) {
            checked.add(s.moduleName());
            for (Asset a : s.assets(t)) {
                String key = s.moduleKey() + "|" + a.id();
                List<Link> ls = links.getOrDefault(key, List.of());
                List<Term> terms = ls.stream().map(Link::term).toList();
                State st = CoverRules.stateFor(terms, today);
                LocalDate until = CoverRules.coveredUntil(terms, today);
                Link shown = ls.stream().filter(l -> st == State.COVERED ? l.term().status().equals("ACTIVE") && !l.term().start().isAfter(today) && !l.term().end().isBefore(today) : true).findFirst().orElse(null);
                String why = excluded.get(key);
                rows.add(new GapRow(s.moduleKey(), s.moduleName(), a.id(), a.name(), a.reference(), a.assetType(), a.acquiredOn(), st.name(), until,
                        shown == null ? null : shown.policyId(), shown == null ? null : shown.policyNumber(), why != null, why));
            }
        }
        rows.sort(Comparator.comparing((GapRow r) -> r.state().equals("COVERED") ? 1 : 0).thenComparing(GapRow::name, String.CASE_INSENSITIVE_ORDER));
        long ex = rows.stream().filter(GapRow::excluded).count();
        Function<String, Long> n = st -> rows.stream().filter(r -> !r.excluded() && r.state().equals(st)).count();
        return new CoverGap(rows.size(), n.apply("COVERED"), n.apply("LAPSED"), n.apply("STARTS_LATER"), n.apply("NONE"), ex, checked, rows);
    }

    /** Assets for the picker on a policy item, with their cover state. */
    @Transactional(readOnly = true)
    public List<AssetHit> lookup(TenantId t, String q) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        CoverGap g = gap(t);
        return g.rows().stream()
                .filter(r -> needle.isEmpty() || r.name().toLowerCase().contains(needle) || (r.reference() != null && r.reference().toLowerCase().contains(needle)))
                .limit(30)
                .map(r -> new AssetHit(r.source(), r.sourceName(), r.assetId(), r.name(), r.reference(), r.assetType(), r.state(), r.coveredUntil()))
                .toList();
    }

    /** Cover for one asset, for a "Covered until…" badge on the asset's own page. */
    @Transactional(readOnly = true)
    public AssetCover coverFor(TenantId t, String source, UUID assetId) {
        LocalDate today = LocalDate.now(SAST);
        List<Link> ls = links(t).getOrDefault(source + "|" + assetId, List.of());
        List<Term> terms = ls.stream().map(Link::term).toList();
        State st = CoverRules.stateFor(terms, today);
        Link shown = ls.stream().filter(l -> l.term().status().equals(st == State.LAPSED ? "LAPSED" : "ACTIVE")).findFirst().orElse(ls.isEmpty() ? null : ls.get(0));
        return new AssetCover(st.name(), CoverRules.coveredUntil(terms, today), shown == null ? null : shown.policyId(), shown == null ? null : shown.policyNumber(), shown == null ? null : shown.insurer());
    }

    /** Finds the asset a policy item points at, or fails: the module must be one the tenant has and the asset must exist. */
    public Asset resolve(TenantId t, String source, UUID assetId) {
        return mine(t).stream().filter(s -> s.moduleKey().equals(source)).findFirst()
                .flatMap(s -> s.find(t, assetId))
                .orElseThrow(() -> new HandyFlowException("That asset could not be found. It may have been sold or removed.", HttpStatus.BAD_REQUEST, "INSURANCE_ASSET_NOT_FOUND"));
    }

    @Transactional
    public void exclude(TenantId t, ExcludeRequest r) {
        resolve(t, r.source(), r.assetId());
        UUID actor = null; String name = null;
        try { actor = TenantContext.getCurrentUserId(); name = TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no signed-in person */ }
        jdbc.update("""
                INSERT INTO ins_asset_exclusions (id, tenant_id, asset_source, asset_id, reason, excluded_by, excluded_name) VALUES (?,?,?,?,?,?,?)
                ON CONFLICT (tenant_id, asset_source, asset_id) DO UPDATE SET reason = EXCLUDED.reason, excluded_by = EXCLUDED.excluded_by, excluded_name = EXCLUDED.excluded_name
                """, UUID.randomUUID(), t.getValue(), r.source(), r.assetId(), r.reason().trim(), actor, name);
    }

    @Transactional
    public void include(TenantId t, String source, UUID assetId) {
        jdbc.update("DELETE FROM ins_asset_exclusions WHERE tenant_id = ? AND asset_source = ? AND asset_id = ?", t.getValue(), source, assetId);
    }
}
