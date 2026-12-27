package za.co.handyflow.platform.measures.application;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.ModuleReads;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.ScopeFilter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Every measure of every module, which of them a person may see, and whose records are in it for them. The one place that decides that. */
@Component
public class Catalogue {

    /** What is in a measure for a person. @param places null: everything. @param why when it is not shown at all: the reason, in words */
    public record Cover(Set<UUID> places, String why) {
        public boolean none() { return why != null; }
    }

    /** @param id a unit of the organisation that a figure can be limited to */
    public record Unit(UUID id, String name, String type) {}

    private final Map<String, Measure> measures = new LinkedHashMap<>();
    private final Map<String, MeasureSource> sources = new HashMap<>();
    private final ModuleReads modules;
    private final ScopeFilter roles;
    private final JdbcTemplate jdbc;

    public Catalogue(List<MeasureSource> all, ModuleReads modules, ScopeFilter roles, JdbcTemplate jdbc) {
        this.modules = modules; this.roles = roles; this.jdbc = jdbc;
        List<Measure> sorted = new ArrayList<>();
        for (MeasureSource s : all) for (Measure m : s.measures()) {
            if (sources.put(m.key, s) != null) throw new IllegalStateException("Two measures are called " + m.key);
            if (!m.problems().isEmpty()) throw new IllegalStateException("The measure " + m.key + " needs " + String.join(", ", m.problems()));
            sorted.add(m);
        }
        sorted.sort(Comparator.comparingInt((Measure x) -> x.rank()).thenComparing(m -> m.key));
        for (Measure m : sorted) measures.put(m.key, m);
    }

    public List<Measure> all() { return List.copyOf(measures.values()); }

    public Measure known(String key) {
        Measure m = key == null ? null : measures.get(key);
        if (m == null) throw new HandyFlowException("There is no measure called " + key + ".", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return m;
    }

    /** The measures this person has a right to, in the order for a home page. */
    public List<Measure> visible(Viewer who) {
        Map<String, Boolean> open = new HashMap<>();
        return measures.values().stream().filter(m -> held(who, m) && open.computeIfAbsent(m.module, x -> modules.open(who.tenant(), x)) && sources.get(m.key).used(who.tenant(), who.person(), m)).toList();
    }

    /** Staff who look into a company from support see no pay and no sick leave, so they get no HR figures either. */
    private static boolean held(Viewer who, Measure m) { return m.allowed(who.held()) && !(who.person() == null && m.module.equals("hr")); }

    /** Refuses with 404 when there is no such measure, and 403 when this person may not see it now. */
    public Measure require(Viewer who, String key) {
        Measure m = known(key);
        if (!held(who, m) || !sources.get(key).used(who.tenant(), who.person(), m)) throw new AccessDeniedException("You may not see " + m.name);
        if (!modules.open(who.tenant(), m.module)) throw new HandyFlowException("This module is not open for your company now.", HttpStatus.FORBIDDEN, "MODULE_NOT_OPEN");
        return m;
    }

    /** @param unit a unit that the person picked, or null */
    public Cover cover(Viewer who, Measure m, UUID unit) {
        if (m.scope() == Measure.Scope.WHOLE_COMPANY) {
            if (unit != null) return new Cover(Set.of(), "These records are not kept by branch");
            // The records do not say which branch they are of, so the only honest figure is the one of the whole company, and that is not theirs to see.
            return roles.units(who.tenant(), who.person(), m.module) == null ? new Cover(null, null) : new Cover(Set.of(), "Only for people who cover the whole company");
        }
        Set<UUID> own = sources.get(m.key).places(who.tenant(), who.person(), m);
        if (unit == null) return new Cover(own, null);
        Set<UUID> there = new HashSet<>(behind(who, unit, source(m)));
        if (own != null) there.retainAll(own);
        return new Cover(there, null);
    }

    private static ScopeFilter.Source source(Measure m) { return m.scope() == Measure.Scope.DEPOT ? ScopeFilter.Source.FUEL_DEPOT : ScopeFilter.Source.INVOICE_BRANCH; }

    private static final String UNDER = "WITH RECURSIVE u (id) AS (SELECT id FROM org_units WHERE id = ? AND tenant_id = ? UNION SELECT o.id FROM org_units o JOIN u ON o.parent_id = u.id WHERE o.tenant_id = ?) ";

    private List<UUID> behind(Viewer who, UUID unit, ScopeFilter.Source source) {
        UUID t = who.tenant().getValue();
        return jdbc.queryForList(UNDER + "SELECT s.source_id FROM org_unit_sources s JOIN u ON u.id = s.org_unit_id WHERE s.tenant_id = ? AND s.source = ?", UUID.class, unit, t, t, t, source.name());
    }

    /** The units that this person can pick: those with at least one depot or branch that they may see. */
    public List<Unit> units(Viewer who) {
        UUID t = who.tenant().getValue();
        Map<String, Set<UUID>> mine = new HashMap<>();
        Set<String> limited = new HashSet<>();
        for (Measure m : visible(who)) {
            if (m.scope() == Measure.Scope.WHOLE_COMPANY || limited.contains(source(m).name())) continue;
            Set<UUID> own = sources.get(m.key).places(who.tenant(), who.person(), m);
            if (own == null) { mine.put(source(m).name(), null); limited.add(source(m).name()); }
            else mine.computeIfAbsent(source(m).name(), x -> new HashSet<>()).addAll(own);
        }
        if (mine.isEmpty()) return List.of();
        Set<UUID> has = new HashSet<>();
        jdbc.query("""
                WITH RECURSIVE up (id, source, source_id) AS (SELECT org_unit_id, source, source_id FROM org_unit_sources WHERE tenant_id = ?
                    UNION SELECT o.parent_id, up.source, up.source_id FROM up JOIN org_units o ON o.id = up.id WHERE o.parent_id IS NOT NULL AND o.tenant_id = ?) SELECT id, source, source_id FROM up""",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                    String s = rs.getString(2);
                    if (mine.containsKey(s) && (mine.get(s) == null || mine.get(s).contains(rs.getObject(3, UUID.class)))) has.add(rs.getObject(1, UUID.class));
                }, t, t);
        return jdbc.query("SELECT id, name, type FROM org_units WHERE tenant_id = ? AND active ORDER BY name", (rs, i) -> new Unit(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), t)
                .stream().filter(u -> has.contains(u.id())).toList();
    }

    /** A unit that this person can pick. One of another company, or one without anything of theirs, does not exist for them. */
    public UUID unit(Viewer who, UUID id) {
        if (id != null && units(who).stream().noneMatch(u -> u.id().equals(id))) throw new HandyFlowException("Branch not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return id;
    }
}
