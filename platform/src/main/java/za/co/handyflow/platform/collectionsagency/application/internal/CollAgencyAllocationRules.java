package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Spreads unassigned accounts over collectors by current workload. Pure; the service reads and writes. Never moves an account that already has a collector. */
public final class CollAgencyAllocationRules {
    private CollAgencyAllocationRules() {}

    public record Collector(UUID id, String name, int openAccounts, BigDecimal openBalance, LocalDate registrationExpiry) {}
    public record Unassigned(UUID accountId, BigDecimal balance) {}
    public record Proposal(UUID accountId, UUID collectorId) {}
    public record Result(List<Proposal> proposals, List<UUID> excludedCollectors, String problem) {}

    /** A collector whose recorded registration has expired is left out; no expiry recorded means no restriction. */
    public static boolean eligible(Collector c, LocalDate today) {
        return c.registrationExpiry() == null || !c.registrationExpiry().isBefore(today);
    }

    /** Largest balances first; each goes to the eligible collector with the fewest accounts (ties: lower balance, then name). */
    public static Result propose(List<Collector> collectors, List<Unassigned> accounts, LocalDate today) {
        List<UUID> excluded = new ArrayList<>();
        Map<UUID, int[]> count = new HashMap<>();
        Map<UUID, BigDecimal> load = new HashMap<>();
        List<Collector> ok = new ArrayList<>();
        for (Collector c : collectors) {
            if (eligible(c, today)) { ok.add(c); count.put(c.id(), new int[]{c.openAccounts()}); load.put(c.id(), c.openBalance() == null ? BigDecimal.ZERO : c.openBalance()); }
            else excluded.add(c.id());
        }
        if (accounts.isEmpty()) return new Result(List.of(), excluded, null);
        if (ok.isEmpty()) return new Result(List.of(), excluded, "There is no collector who can take accounts. Add a collector, or check registration dates.");
        List<Unassigned> sorted = new ArrayList<>(accounts);
        sorted.sort(Comparator.comparing((Unassigned u) -> u.balance() == null ? BigDecimal.ZERO : u.balance()).reversed().thenComparing(Unassigned::accountId));
        List<Proposal> out = new ArrayList<>();
        for (Unassigned u : sorted) {
            Collector best = Collections.min(ok, Comparator.<Collector>comparingInt(c -> count.get(c.id())[0])
                    .thenComparing(c -> load.get(c.id())).thenComparing(c -> c.name() == null ? "" : c.name()).thenComparing(Collector::id));
            out.add(new Proposal(u.accountId(), best.id()));
            count.get(best.id())[0]++;
            load.merge(best.id(), u.balance() == null ? BigDecimal.ZERO : u.balance(), BigDecimal::add);
        }
        return new Result(out, excluded, null);
    }
}
