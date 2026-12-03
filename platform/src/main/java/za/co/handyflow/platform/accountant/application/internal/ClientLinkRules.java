package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.util.*;

/** Ownership and office links between clients. Pure, so it is tested without Spring. */
public final class ClientLinkRules {
    private ClientLinkRules() {}

    public static final Set<String> KINDS = Set.of("SHAREHOLDER", "DIRECTOR", "TRUSTEE", "BENEFICIARY", "MEMBER", "PARTNER");
    /** Kinds that carry a percentage. */
    public static final Set<String> WITH_PERCENT = Set.of("SHAREHOLDER", "MEMBER", "PARTNER");

    public record Existing(UUID holderClientId, String holderName, String kind, BigDecimal percent) {}

    /**
     * Null when the link may be added, otherwise why not.
     *
     * @param holderClientId the holder when it is a client, else null
     * @param holderName     the holder when it is not a client, else null
     * @param existing       the links already on this entity
     * @param ownership      owner client id to the client ids it holds shares, membership or partnership in, across the practice
     */
    public static String problem(UUID entityId, UUID holderClientId, String holderName, String kind, BigDecimal percent,
                                 List<Existing> existing, Map<UUID, Set<UUID>> ownership) {
        boolean hasClient = holderClientId != null, hasName = holderName != null && !holderName.isBlank();
        if (hasClient == hasName) return "Choose either a client or a person's name as the holder";
        if (hasName && holderName.trim().length() > 200) return "Keep the name to 200 characters";
        if (kind == null || !KINDS.contains(kind)) return "Choose how the holder is linked: shareholder, director, trustee, beneficiary, member or partner";
        if (hasClient && holderClientId.equals(entityId)) return "A client cannot be linked to itself";
        if (WITH_PERCENT.contains(kind)) {
            if (percent == null) return "Give the percentage held";
            if (percent.signum() <= 0 || percent.compareTo(new BigDecimal("100")) > 0) return "The percentage must be above 0 and at most 100";
        } else if (percent != null) return "A " + kind.toLowerCase() + " has no percentage";
        for (Existing e : existing) {
            boolean same = hasClient ? holderClientId.equals(e.holderClientId())
                    : e.holderName() != null && e.holderName().trim().equalsIgnoreCase(holderName.trim());
            if (same && kind.equals(e.kind())) return "This link already exists";
        }
        if (WITH_PERCENT.contains(kind)) {
            BigDecimal total = percent;
            for (Existing e : existing) if (kind.equals(e.kind()) && e.percent() != null) total = total.add(e.percent());
            if (total.compareTo(new BigDecimal("100")) > 0)
                return "The " + kind.toLowerCase() + " holdings would add up to " + total.stripTrailingZeros().toPlainString() + "%, which is more than 100%";
        }
        if (hasClient && WITH_PERCENT.contains(kind) && reaches(entityId, holderClientId, ownership))
            return "That would make the two clients own each other, directly or through other clients";
        return null;
    }

    /** True when {@code from} already owns {@code target}, directly or through others. {@code owns} maps owner to the entities it holds. */
    static boolean reaches(UUID from, UUID target, Map<UUID, Set<UUID>> owns) {
        Deque<UUID> todo = new ArrayDeque<>(List.of(from));
        Set<UUID> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            UUID x = todo.pop();
            if (!seen.add(x)) continue;
            for (UUID next : owns.getOrDefault(x, Set.of())) {
                if (next.equals(target)) return true;
                todo.push(next);
            }
        }
        return false;
    }

    /** Percent still unallocated for a kind, floored at zero. */
    public static BigDecimal unallocated(String kind, List<Existing> existing) {
        BigDecimal used = BigDecimal.ZERO;
        for (Existing e : existing) if (kind.equals(e.kind()) && e.percent() != null) used = used.add(e.percent());
        BigDecimal left = new BigDecimal("100").subtract(used);
        return left.signum() < 0 ? BigDecimal.ZERO : left;
    }
}
