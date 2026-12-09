package za.co.handyflow.platform.debtcollection.application.internal;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Evidence named on a handover must be evidence kept on that same case. Pure; the service supplies the case's own list. */
public final class HandoverEvidenceRules {
    private HandoverEvidenceRules() {}

    /** The requested ids that are not among the case's own evidence, in a stable order. Empty means all are fine. */
    public static Set<UUID> foreign(Collection<UUID> requested, Collection<UUID> caseOwn) {
        Set<UUID> out = new TreeSet<>();
        if (requested == null) return out;
        Set<UUID> own = caseOwn == null ? Set.of() : Set.copyOf(caseOwn);
        for (UUID id : requested) if (id == null || !own.contains(id)) { if (id != null) out.add(id); }
        return out;
    }

    public static boolean hasNull(Collection<UUID> requested) {
        return requested != null && requested.stream().anyMatch(java.util.Objects::isNull);
    }
}
