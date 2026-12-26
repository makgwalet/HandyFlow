package za.co.handyflow.platform.billing.domain.model;

import za.co.handyflow.platform.billing.ModuleRules;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.Account;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.ModuleRow;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSnapshot.Module;
import za.co.handyflow.platform.shared.EntitlementSnapshot.Source;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.EntitlementState.Access;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Works out what a company has, from its rows and the time. Pure: no Spring, no database, no switches.
 * Anything missing or contradictory gives less access, never more.
 */
public final class EntitlementCalculator {

    /** Read-only time after a cancellation, an unpaid trial or the last priced module (decision D-04). The same length as the payment recovery period. */
    static final Duration READ_ONLY = Duration.ofDays(PaymentFailureRules.RECOVERY_DAYS);

    private record StateUntil(EntitlementState state, Instant until) {}

    private EntitlementCalculator() {}

    public static EntitlementSnapshot calculate(EntitlementFacts f, Instant now) {
        StateUntil s = state(f, now);
        return new EntitlementSnapshot(f.tenantId(), s.state(), accountOpen(f.account()), s.until(), modules(f, s.state(), now),
                f.usageTier(), f.limits(), f.version());
    }

    private static boolean accountOpen(Account a) {
        return a != null && switch (a.status()) {
            case PILOT, ACTIVE, PAST_DUE -> true;
            case SUSPENDED, CANCELLED -> false;
        };
    }

    private static StateUntil state(EntitlementFacts f, Instant now) {
        if ("CANCELLED".equals(f.tenantStatus())) return new StateUntil(EntitlementState.CLOSED, null);
        Account a = f.account();
        // Only a person sets tenants.status to SUSPENDED; the unpaid clock changes the subscription alone. So a person's decision wins.
        if (a == null || "SUSPENDED".equals(f.tenantStatus())) return restricted();
        return switch (a.status()) {
            case PILOT -> {
                if (a.pilotEndsAt() == null) yield restricted();
                yield now.isBefore(a.pilotEndsAt()) ? new StateUntil(EntitlementState.TRIAL, a.pilotEndsAt()) : readOnlyFrom(a.pilotEndsAt(), now);
            }
            case ACTIVE -> active(f, now);
            case PAST_DUE -> unpaid(a.pastDueSince(), now, true);
            case SUSPENDED -> {
                if (a.pastDueSince() != null) yield unpaid(a.pastDueSince(), now, false);
                yield a.pilotEndsAt() != null && !now.isBefore(a.pilotEndsAt()) ? readOnlyFrom(a.pilotEndsAt(), now) : restricted();
            }
            case CANCELLED -> {
                if (a.cancelledAt() == null) yield restricted();
                // Time that was not paid for is not owed: with an unpaid invoice, read-only starts at the cancellation.
                Instant paidUntil = a.pastDueSince() == null && a.periodEnd() != null && a.periodEnd().isAfter(a.cancelledAt()) ? a.periodEnd() : a.cancelledAt();
                yield now.isBefore(paidUntil) ? new StateUntil(EntitlementState.CANCELLING, paidUntil) : readOnlyFrom(paidUntil, now);
            }
        };
    }

    /** ACTIVE, unless a tier change is booked or every module the company pays for has been cancelled and is running out. */
    private static StateUntil active(EntitlementFacts f, Instant now) {
        Instant lastEnds = null;
        boolean running = false;
        for (ModuleRow m : f.modules()) {
            if (!sold(m)) continue;
            if ("CANCELLED".equals(m.status()) && after(m.accessUntil(), now)) lastEnds = later(lastEnds, m.accessUntil());
            else if (live(m, now)) running = true;
        }
        if (!running && lastEnds != null) return new StateUntil(EntitlementState.CANCELLING, lastEnds);
        boolean booked = f.modules().stream().anyMatch(m -> m.changeBooked() && live(m, now));
        return new StateUntil(booked ? EntitlementState.CHANGE_SCHEDULED : EntitlementState.ACTIVE, null);
    }

    private static StateUntil unpaid(Instant since, Instant now, boolean graceOpen) {
        if (since == null) return restricted();
        PaymentFailureRules.Stage stage = PaymentFailureRules.stage(since, now);
        return switch (stage.access()) {
            case FULL -> graceOpen ? new StateUntil(EntitlementState.PAST_DUE, stage.graceEndsAt()) : restricted();
            case READ_ONLY -> new StateUntil(EntitlementState.READ_ONLY, stage.recoveryEndsAt());
            case RESTRICTED -> restricted();
        };
    }

    private static StateUntil readOnlyFrom(Instant start, Instant now) {
        Instant end = start.plus(READ_ONLY);
        return now.isBefore(end) ? new StateUntil(EntitlementState.READ_ONLY, end) : restricted();
    }

    private static StateUntil restricted() { return new StateUntil(EntitlementState.RESTRICTED, null); }

    private static Map<String, Module> modules(EntitlementFacts f, EntitlementState state, Instant now) {
        Map<String, Module> out = new HashMap<>();
        boolean earnsFreeCore = state == EntitlementState.TRIAL;   // decision D-01: the free core is included during a trial
        Instant lastPricedEnd = null;
        for (ModuleRow m : f.modules()) {
            String key = ModuleRules.normalise(m.key());
            if (key == null) continue;
            Module module = module(key, m, now);
            if (module == null) continue;
            out.merge(key, module, (x, y) -> x.access().compareTo(y.access()) <= 0 ? x : y);
            // A legacy module is not paid for, so it does not earn the free core; neither does one priced at R0 (decision D-06).
            if (!sold(m) || !module.priced() || module.source() == Source.LEGACY) continue;
            if (module.access() == Access.FULL) earnsFreeCore = true;
            else lastPricedEnd = later(lastPricedEnd, ended(m));
        }
        for (String key : ModuleRules.FREE_CORE) {
            Module core = null;
            if (earnsFreeCore) core = new Module(key, Source.FREE_CORE, Access.FULL, null, false, null);
            else if (lastPricedEnd != null) core = afterEnd(key, Source.FREE_CORE, null, false, lastPricedEnd, now);
            if (core != null) out.merge(key, core, (x, y) -> x.access().compareTo(y.access()) <= 0 ? x : y);
        }
        return out;
    }

    private static Module module(String key, ModuleRow m, Instant now) {
        boolean priced = m.price() != null && m.price().signum() > 0;
        if (live(m, now)) {
            boolean trial = "TRIAL".equals(m.status());
            return new Module(key, trial ? Source.TRIAL : Source.SUBSCRIBED, Access.FULL, m.tier(), priced,
                    trial ? m.trialEndsAt() : "CANCELLED".equals(m.status()) ? m.accessUntil() : null);
        }
        if (m.legacyAccess()) return new Module(key, Source.LEGACY, Access.FULL, m.tier(), priced, null);
        Instant ended = ended(m);
        return ended == null ? null : afterEnd(key, Source.SUBSCRIBED, m.tier(), priced, ended, now);
    }

    private static Module afterEnd(String key, Source source, String tier, boolean priced, Instant ended, Instant now) {
        Instant end = ended.plus(READ_ONLY);
        return now.isBefore(end) ? new Module(key, source, Access.READ_ONLY, tier, priced, end) : new Module(key, source, Access.EXPORT_ONLY, tier, priced, null);
    }

    private static boolean live(ModuleRow m, Instant now) {
        return switch (m.status()) {
            case "ACTIVE" -> true;
            case "TRIAL" -> after(m.trialEndsAt(), now);
            case "CANCELLED" -> after(m.accessUntil(), now);
            default -> false;   // SUSPENDED and LEGACY
        };
    }

    /** When a customer's own access ran out. Null when staff switched the module off or suspended it: that is not a customer leaving. */
    private static Instant ended(ModuleRow m) {
        return switch (m.status()) {
            case "TRIAL" -> m.trialEndsAt();
            case "CANCELLED" -> m.accessUntil();
            default -> null;
        };
    }

    /** A module that is sold on its own, so not the free core and not a shared service. */
    private static boolean sold(ModuleRow m) { return ModuleRules.kind(m.key()) == ModuleRules.Kind.PAID; }

    private static boolean after(Instant t, Instant now) { return t != null && t.isAfter(now); }

    private static Instant later(Instant a, Instant b) { return a == null || (b != null && b.isAfter(a)) ? b : a; }
}
