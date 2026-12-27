package za.co.handyflow.platform.settings.application;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.AccessRules;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.settings.application.SettingPlaces.At;
import za.co.handyflow.platform.settings.application.SettingStore.Line;
import za.co.handyflow.platform.settings.application.SettingsRegistry.Entry;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Place;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shows and saves settings. Each one is asked three things here, whatever the screen shows: does the company have the module, does this person hold one of its rights, and does
 * that right cover the place. Without the first two the setting does not exist for them.
 */
@Service
@RequiredArgsConstructor
public class SettingsService {

    public static final int MOST_CHANGES = 100, HISTORY_SHOWN = 100, BOOK_AHEAD_DAYS = 731;

    /** @param rights the permissions in the token */
    public record Who(TenantId tenant, UUID person, Set<String> rights) {}

    public record Setting(String key, String type, String label, String help, String unit, boolean required, Object standard, String least, String most, List<SettingDefinition.Choice> choices, boolean perBranch,
                          boolean sensitive, boolean reason, boolean mayChange) {}
    /** @param screen set for a list or tool with its own screen; then there are no settings */
    public record Card(String key, String title, String help, String screen, List<Setting> settings) {}
    /** @param module null for a central part @param readOnly the company may look but not change now */
    public record Section(String key, String title, String module, boolean readOnly, List<Card> cards) {}
    public record Definitions(List<Section> sections, List<SettingPlaces.Entity> entities, List<SettingPlaces.Unit> units) {}

    /** @param place STANDARD, COMPANY, ENTITY or UNIT @param name of the entity or unit */
    public record From(String place, String name) {}
    public record Booked(UUID id, Object value, boolean reset, Instant startsAt, String by) {}
    /** @param own it was set at this very place, so it can be reset @param without what a reset would leave @param version to send back with a change */
    public record Value(String key, Object value, From from, boolean own, Object without, From withoutFrom, String version, boolean mayChange, List<Booked> booked) {}
    public record Values(String scope, String name, List<Value> values) {}

    /** Exactly one of value, reset and restore counts. @param restore a version from the history @param version what {@link Value#version} said */
    public record Change(String key, Object value, Boolean reset, Integer restore, String version) {}
    public record Save(List<Change> changes, String reason, LocalDate startsOn) {}

    /** @param kind SET, RESET, or FOUND for a change that did not go through Settings @param state LIVE, BOOKED, CANCELLED or FAILED @param now it is the one that counts */
    public record Past(UUID id, int version, String kind, String state, Object before, Object after, String by, Instant at, Instant startsAt, String reason, String note, boolean now, boolean mayRestore) {}

    public record Problem(String field, String code, String message) {}

    /** A save that did not happen. {@code data} is the list of problems, or with VERSION_CONFLICT the values as they are now. */
    public static class Refused extends RuntimeException {
        public final HttpStatus status;
        public final String code;
        public final transient Object data;
        public Refused(HttpStatus status, String code, String message, Object data) { super(message); this.status = status; this.code = code; this.data = data; }
    }

    private final SettingsRegistry registry;
    private final SettingPlaces places;
    private final SettingStore store;
    private final FeatureGuard modules;
    private final ScopeFilter scopes;
    private final BusinessCalendar calendar;

    // ── What there is ───────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Definitions definitions(Who who) {
        Asked asked = new Asked(who);
        Map<String, List<Card>> core = new LinkedHashMap<>();
        SettingsRegistry.SECTIONS.keySet().forEach(k -> core.put(k, new ArrayList<>()));
        List<Section> out = new ArrayList<>();
        boolean branches = false;
        for (SettingsContributor c : registry.contributors()) {
            if (!asked.has(c)) continue;
            Map<String, List<Card>> cards = c.module().equals(SettingsContributor.CORE) ? core : new HashMap<>(Map.of("", new ArrayList<>()));
            for (var g : c.groups()) {
                List<Setting> seen = g.settings().stream().filter(asked::sees).map(d -> setting(d, asked.maySomewhere(c, d))).toList();
                if (seen.isEmpty()) continue;
                branches |= seen.stream().anyMatch(Setting::perBranch);
                cards.get(cards == core ? g.section() : "").add(new Card(g.key(), g.title(), g.help(), null, seen));
            }
            for (var p : c.panels()) if (p.rights().stream().anyMatch(who.rights()::contains))
                cards.get(cards == core ? p.section() : "").add(new Card(p.key(), p.title(), p.help(), p.screen(), List.of()));
            if (cards != core && !cards.get("").isEmpty()) out.add(new Section(c.module(), c.title(), c.module(), asked.readOnly(c), cards.get("")));
        }
        List<Section> all = new ArrayList<>();
        core.forEach((k, cards) -> { if (!cards.isEmpty()) all.add(new Section(k, SettingsRegistry.SECTIONS.get(k), null, false, cards)); });
        all.addAll(out);
        if (!branches) return new Definitions(all, List.of(), List.of());
        Set<UUID> reach = asked.reach();
        return new Definitions(all, reach == null ? places.entities(who.tenant()) : List.of(), places.units(who.tenant()).stream().filter(u -> reach == null || reach.contains(u.id())).toList());
    }

    private static Setting setting(SettingDefinition d, boolean mayChange) {
        return new Setting(d.key(), d.type().name(), d.label(), d.help(), d.unit(), d.required(), SettingRules.shown(d, d.standard()), d.least() == null ? null : d.least().toPlainString(),
                d.most() == null ? null : d.most().toPlainString(), d.choices(), d.places().contains(Place.UNIT), d.sensitive(), d.reason(), mayChange);
    }

    // ── What is set ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Values values(Who who, String scope) {
        Asked asked = new Asked(who);
        At at = at(asked, scope);
        return new Values(at.text(), at.name(), values(asked, at, asked.visible(at)));
    }

    private At at(Asked asked, String scope) {
        At at = places.find(asked.who.tenant(), scope);
        if (at.place() != Place.COMPANY && asked.visible(at).isEmpty()) throw SettingPlaces.notFound();
        return at;
    }

    private List<Value> values(Asked asked, At at, Collection<Entry> entries) {
        State s = state(asked.who.tenant(), at, entries);
        Map<String, List<Booked>> booked = new HashMap<>();
        for (Line l : store.booked(asked.who.tenant(), at)) registry.find(l.key()).ifPresent(e -> booked.computeIfAbsent(l.key(), k -> new ArrayList<>())
                .add(new Booked(l.id(), SettingRules.shown(e.setting(), SettingsRegistry.typed(e, l).map(v -> v[0]).orElse(null)), l.kind().equals("RESET"), l.startsAt(), l.byName())));
        List<Value> out = new ArrayList<>();
        for (Entry e : entries) {
            Now n = s.of(e);
            out.add(new Value(e.setting().key(), SettingRules.shown(e.setting(), n.value()), n.from(), n.own(), SettingRules.shown(e.setting(), n.without()), n.withoutFrom(), n.token(),
                    asked.mayChange(e, at), booked.getOrDefault(e.setting().key(), List.of())));
        }
        return out;
    }

    private record Now(Object value, From from, boolean own, Object without, From withoutFrom, String token) {}

    /** The values of the entries at one place, and everything they come from. */
    private final class State {
        final At at; final List<At> above; final List<Line> lines; final Map<SettingsContributor, Map<String, Object>> company = new HashMap<>(); final TenantId tenant;
        State(TenantId tenant, At at, List<At> above, List<Line> lines) { this.tenant = tenant; this.at = at; this.above = above; this.lines = lines; }

        Object company(Entry e) { return company.computeIfAbsent(e.by(), c -> c.read(tenant)).get(e.setting().key()); }
        Line line(Entry e) { return lines.stream().filter(l -> l.key().equals(e.setting().key()) && l.isAt(at)).findFirst().orElse(null); }

        Now of(Entry e) {
            Object ofCompany = company(e);
            Line line = line(e);
            int version = line == null ? 0 : line.version();
            boolean standard = SettingRules.same(ofCompany, e.setting().standard());
            From company = new From(standard ? "STANDARD" : "COMPANY", null);
            // A name of the company has no standard value to go back to.
            boolean back = !e.setting().required() || e.setting().standard() != null;
            if (at.place() == Place.COMPANY) return new Now(ofCompany, company, !standard && back, e.setting().standard(), new From("STANDARD", null), SettingRules.token(version, ofCompany));
            var own = SettingOverridesImpl.nearest(e, above.subList(0, 1), lines);
            var next = SettingOverridesImpl.nearest(e, above.subList(1, above.size()), lines);
            Object without = next.isPresent() ? next.get().value() : ofCompany;
            From withoutFrom = next.map(n -> new From(n.at().place().name(), n.at().name())).orElse(company);
            return own.isPresent() ? new Now(own.get().value(), new From(at.place().name(), at.name()), true, without, withoutFrom, SettingRules.token(version, own.get().value()))
                    : new Now(without, withoutFrom, false, without, withoutFrom, SettingRules.token(version, null));
        }
    }

    private State state(TenantId tenant, At at, Collection<Entry> entries) {
        List<At> above = at.place() == Place.COMPANY ? List.of(at) : places.above(tenant, at);
        return new State(tenant, at, above, store.now(tenant, entries.stream().map(e -> e.setting().key()).toList(), above));
    }

    // ── Changing ────────────────────────────────────────────────────────────────────────────────────────────────────

    /** All of it or none of it. */
    @Transactional
    public void save(Who who, String scope, Save save) {
        Asked asked = new Asked(who);
        At at = at(asked, scope);
        if (save.changes() == null || save.changes().isEmpty()) throw invalid(List.of(new Problem("changes", "REQUIRED", "There is nothing to save.")));
        if (save.changes().size() > MOST_CHANGES) throw invalid(List.of(new Problem("changes", "TOO_MANY", "Save at most " + MOST_CHANGES + " changes at a time.")));

        Map<String, Change> wanted = new LinkedHashMap<>();
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (Change c : save.changes()) {
            Entry e = c.key() == null ? null : asked.visible(at).stream().filter(x -> x.setting().key().equals(c.key())).findFirst().orElse(null);
            if (e == null) throw SettingPlaces.notFound();
            if (wanted.put(c.key(), c) != null) throw invalid(List.of(new Problem(c.key(), "TWICE", "It is in the list twice.")));
            if (!asked.mayChange(e, at)) throw asked.why(e);
            entries.put(c.key(), e);
        }
        Instant start = start(who.tenant(), save.startsOn());

        store.lock(who.tenant());
        State s = state(who.tenant(), at, entries.values());
        List<Entry> clash = entries.values().stream().filter(e -> !s.of(e).token().equals(wanted.get(e.setting().key()).version())).toList();
        if (!clash.isEmpty()) throw new Refused(HttpStatus.CONFLICT, "VERSION_CONFLICT", clash.size() == 1 ? "Somebody else changed \"" + clash.get(0).setting().label() + "\" in the meantime."
                : "Somebody else changed " + clash.size() + " of these in the meantime.", values(asked, at, clash));

        // Each value by itself.
        List<Problem> problems = new ArrayList<>();
        Map<String, Object> after = new LinkedHashMap<>();
        Set<String> reset = new HashSet<>();
        for (Entry e : entries.values()) {
            Change c = wanted.get(e.setting().key());
            String field = e.setting().key(), why = SettingRules.reasonProblem(e.setting().reason(), save.reason());
            if (why != null) problems.add(new Problem(field, "REASON_REQUIRED", why));
            try {
                if (Boolean.TRUE.equals(c.reset())) {
                    if (at.place() == Place.COMPANY && e.setting().required() && e.setting().standard() == null) problems.add(new Problem(field, "INVALID", "This cannot be empty."));
                    reset.add(field);
                }
                else if (c.restore() != null) {
                    Line old = store.history(who.tenant(), field, at, Integer.MAX_VALUE).stream().filter(l -> l.version() == c.restore() && l.state().equals("LIVE")).findFirst().orElseThrow(SettingPlaces::notFound);
                    if (old.kind().equals("RESET")) reset.add(field);
                    else after.put(field, SettingRules.read(e.setting(), old.shape() == e.setting().shape() ? old.value() : e.by().convert(field, old.shape(), old.value())));
                } else after.put(field, SettingRules.read(e.setting(), c.value()));
            } catch (SettingRules.Wrong x) { problems.add(new Problem(field, "INVALID", x.getMessage())); }
        }
        if (!problems.isEmpty()) throw invalid(problems);
        for (String key : reset) after.put(key, s.of(entries.get(key)).without());

        // What stays as it was is not a change. Resetting a branch that has no value of its own is nothing either.
        after.entrySet().removeIf(x -> {
            Now n = s.of(entries.get(x.getKey()));
            return start == null && (reset.contains(x.getKey()) && !n.own() || !reset.contains(x.getKey()) && (n.own() || at.place() == Place.COMPANY) && SettingRules.same(n.value(), x.getValue()));
        });
        if (after.isEmpty()) return;

        // Then card by card, with the rules across its fields.
        Map<SettingsContributor.Group, Set<String>> cards = new LinkedHashMap<>();
        after.keySet().forEach(k -> cards.computeIfAbsent(entries.get(k).group(), g -> new LinkedHashSet<>()).add(k));
        Map<SettingsContributor.Group, Map<String, Object>> whole = new HashMap<>();
        for (var card : cards.entrySet()) {
            SettingsContributor by = entries.get(card.getValue().iterator().next()).by();
            Map<String, Object> values = wholeCard(who.tenant(), at, by, card.getKey());
            card.getValue().forEach(k -> values.put(k, after.get(k)));
            whole.put(card.getKey(), values);
            by.check(card.getKey().key(), values).forEach((field, message) -> problems.add(new Problem(field, "INVALID", message)));
        }
        if (!problems.isEmpty()) throw invalid(problems);

        UUID change = UUID.randomUUID();
        String reason = save.reason() == null || save.reason().isBlank() ? null : save.reason().trim();
        if (at.place() == Place.COMPANY) for (String k : after.keySet()) rememberWhatWasThere(who.tenant(), entries.get(k), s, change);
        if (at.place() == Place.COMPANY && start == null) for (var card : cards.entrySet()) {
            SettingsContributor by = entries.get(card.getValue().iterator().next()).by();
            write(by, new SettingsContributor.Write(who.tenant(), who.person(), card.getKey().key(), whole.get(card.getKey()), card.getValue(), intersect(card.getValue(), reset), reason));
            // The module may have tidied the value, and what it holds is what counts.
            Map<String, Object> kept = by.read(who.tenant());
            card.getValue().forEach(k -> after.put(k, kept.get(k)));
        }
        for (var x : after.entrySet()) {
            SettingDefinition d = entries.get(x.getKey()).setting();
            store.add(who.tenant(), new SettingStore.New(d.key(), at, reset.contains(d.key()) ? "RESET" : "SET", start == null ? "LIVE" : "BOOKED", d.shape(), x.getValue(), s.of(entries.get(d.key())).value(),
                    d.sensitive(), start == null ? Instant.now() : start, change, who.person(), reason));
        }
    }

    private static Set<String> intersect(Set<String> a, Set<String> b) { Set<String> out = new LinkedHashSet<>(a); out.retainAll(b); return out; }

    private Map<String, Object> wholeCard(TenantId tenant, At at, SettingsContributor by, SettingsContributor.Group card) {
        List<Entry> all = card.settings().stream().map(d -> new Entry(by, card, d)).toList();
        State s = state(tenant, at, all);
        Map<String, Object> out = new LinkedHashMap<>();
        all.forEach(e -> out.put(e.setting().key(), s.of(e).value()));
        return out;
    }

    /** The first change here, or one after the module's old screen was used: the value that is about to go is written down first, so that it can be restored. */
    private void rememberWhatWasThere(TenantId tenant, Entry e, State s, UUID change) {
        Line last = s.line(e);
        Object now = s.company(e);
        if (last != null && SettingRules.same(SettingsRegistry.typed(e, last).map(v -> v[0]).orElse(null), now)) return;
        SettingDefinition d = e.setting();
        store.add(tenant, new SettingStore.New(d.key(), At.COMPANY, "FOUND", "LIVE", d.shape(), now, last == null ? null : SettingsRegistry.typed(e, last).map(v -> v[0]).orElse(null), d.sensitive(), Instant.now(), change, null, null));
    }

    /** A module that refuses says so in words; those belong beside the fields. */
    static void write(SettingsContributor by, SettingsContributor.Write w) {
        try { by.write(w); }
        catch (IllegalArgumentException | BusinessException e) { throw invalid(List.of(new Problem(w.changed().iterator().next(), "INVALID", e.getMessage()))); }
        catch (HandyFlowException e) {
            if (e.getStatus().value() >= 500) throw e;
            throw invalid(List.of(new Problem(w.changed().iterator().next(), e.getErrorCode(), e.getMessage())));
        }
    }

    private static Refused invalid(List<Problem> problems) {
        return new Refused(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", problems.size() == 1 ? problems.get(0).message() : problems.size() + " settings need attention.", problems);
    }

    /** Null: now. A day starts at midnight where the company is. */
    private Instant start(TenantId tenant, LocalDate day) {
        if (day == null) return null;
        LocalDate today = BusinessCalendar.todayOf(calendar, tenant);
        if (day.equals(today)) return null;
        if (day.isBefore(today) || day.isAfter(today.plusDays(BOOK_AHEAD_DAYS))) throw invalid(List.of(new Problem("startsOn", "INVALID", "Choose today or a day in the next two years.")));
        return BusinessTime.dayRange(BusinessCalendar.zoneOf(calendar, tenant), day)[0];
    }

    // ── History ─────────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Past> history(Who who, String key, String scope) {
        Asked asked = new Asked(who);
        At at = at(asked, scope);
        Entry e = asked.visible(at).stream().filter(x -> x.setting().key().equals(key)).findFirst().orElseThrow(SettingPlaces::notFound);
        boolean may = asked.mayChange(e, at);
        // Those who may change it need it to restore; anybody else needs the right to read the audit trail.
        if (!asked.holds(e.setting().write()) && !who.rights().contains("AUDIT_READ")) throw new HandyFlowException("You need the right to change this setting, or to read the audit trail, to see its history.", HttpStatus.FORBIDDEN, "PERMISSION_DENIED");
        SettingDefinition d = e.setting();
        Line now = store.now(who.tenant(), List.of(key), List.of(at)).stream().findFirst().orElse(null);
        List<Past> out = new ArrayList<>();
        // Changed in the module's own screen since the last line: say so, although nobody wrote it down.
        Object current = at.place() == Place.COMPANY ? state(who.tenant(), at, List.of(e)).company(e) : null;
        Object last = now == null ? null : SettingsRegistry.typed(e, now).map(v -> v[0]).orElse(null);
        boolean elsewhere = at.place() == Place.COMPANY && now != null && !SettingRules.same(last, current);
        if (elsewhere) out.add(new Past(null, 0, "FOUND", "LIVE", SettingRules.shown(d, last), SettingRules.shown(d, current), null, null, null, null, null, true, false));
        for (Line l : store.history(who.tenant(), key, at, HISTORY_SHOWN)) {
            boolean counts = !elsewhere && now != null && now.id().equals(l.id());
            out.add(new Past(l.id(), l.version(), l.kind(), l.state(), shown(d, l.before()), shown(d, l.value()), l.byName(), l.at(), l.startsAt(), l.reason(), l.note(), counts,
                    may && !counts && l.state().equals("LIVE")));
        }
        return out;
    }

    /** Old lines are shown as they were, also when the rules have changed since. */
    private static Object shown(SettingDefinition d, Object raw) { return SettingRules.shown(d, raw); }

    @Transactional
    public void cancel(Who who, UUID id) {
        Line l = store.one(who.tenant(), id).stream().findFirst().orElseThrow(SettingPlaces::notFound);
        Asked asked = new Asked(who);
        At at = at(asked, l.unit() != null ? "UNIT:" + l.unit() : l.entity() != null ? "ENTITY:" + l.entity() : "COMPANY");
        Entry e = asked.visible(at).stream().filter(x -> x.setting().key().equals(l.key())).findFirst().orElseThrow(SettingPlaces::notFound);
        if (!asked.mayChange(e, at)) throw asked.why(e);
        if (!l.startsAt().isAfter(Instant.now()) || !store.close(who.tenant(), id, "CANCELLED", who.person(), null))
            throw new HandyFlowException("This change has started or was cancelled already.", HttpStatus.CONFLICT, "ALREADY_DONE");
    }

    // ── Who may ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The answers for one request, each looked up once. */
    private final class Asked {
        final Who who;
        private final Map<String, AccessRules.Verdict[]> modulesSeen = new HashMap<>();
        private final Map<String, java.util.Optional<Set<UUID>>> places = new HashMap<>();

        Asked(Who who) { this.who = who; }

        private AccessRules.Verdict verdict(SettingsContributor c, boolean write) {
            if (c.module().equals(SettingsContributor.CORE)) return AccessRules.Verdict.ALLOW;
            return modulesSeen.computeIfAbsent(c.module(), k -> new AccessRules.Verdict[]{modules.verdict(who.tenant(), k, AccessRules.Action.READ), modules.verdict(who.tenant(), k, AccessRules.Action.WRITE)})[write ? 1 : 0];
        }

        boolean has(SettingsContributor c) { return verdict(c, false) == AccessRules.Verdict.ALLOW; }
        boolean readOnly(SettingsContributor c) { return verdict(c, true) != AccessRules.Verdict.ALLOW; }
        boolean holds(Set<String> any) { return any.stream().anyMatch(who.rights()::contains); }
        boolean sees(SettingDefinition d) { return holds(d.read()) || holds(d.write()); }

        /** Where one right of this person applies; null is everywhere. */
        private Set<UUID> where(String right) { return places.computeIfAbsent(right, r -> java.util.Optional.ofNullable(scopes.unitsFor(who.tenant(), who.person(), r))).orElse(null); }

        private boolean covers(Set<String> any, At at) {
            for (String r : any) if (who.rights().contains(r)) {
                Set<UUID> w = where(r);
                if (w == null || at.unit() != null && w.contains(at.unit())) return true;
            }
            return false;
        }

        boolean maySomewhere(SettingsContributor c, SettingDefinition d) {
            if (readOnly(c)) return false;
            for (String r : d.write()) if (who.rights().contains(r)) {
                Set<UUID> w = where(r);
                if (w == null || d.places().contains(Place.UNIT) && !w.isEmpty()) return true;
            }
            return false;
        }

        boolean mayChange(Entry e, At at) { return !readOnly(e.by()) && covers(e.setting().write(), at); }

        HandyFlowException why(Entry e) {
            if (readOnly(e.by())) return new HandyFlowException("This is read-only until your subscription is paid.", HttpStatus.PAYMENT_REQUIRED, FeatureGuard.READ_ONLY_CODE);
            return new HandyFlowException(holds(e.setting().write()) ? "Your role covers only some branches. Choose one of them, or ask somebody whose role covers the whole company." : "You may see \"" + e.setting().label()
                    + "\" but not change it.", HttpStatus.FORBIDDEN, "PERMISSION_DENIED");
        }

        List<Entry> visible(At at) {
            return registry.all().stream().filter(e -> has(e.by()) && e.setting().places().contains(at.place()) && sees(e.setting())
                    && (at.place() == Place.COMPANY || covers(e.setting().read(), at) || covers(e.setting().write(), at))).toList();
        }

        /** The units this person can choose; null is all. */
        Set<UUID> reach() {
            Set<UUID> out = new HashSet<>();
            for (Entry e : registry.all()) if (has(e.by()) && e.setting().places().contains(Place.UNIT)) {
                Set<String> rights = new HashSet<>(e.setting().read());
                rights.addAll(e.setting().write());
                for (String r : rights) if (who.rights().contains(r)) { Set<UUID> w = where(r); if (w == null) return null; out.addAll(w); }
            }
            return out;
        }
    }
}
