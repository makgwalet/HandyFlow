package za.co.handyflow.platform.shared;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A module's measures, and whose records each person may see in them. */
public interface MeasureSource {

    List<Measure> measures();

    /**
     * The depots or branches this person may see. Null: all of them, and what has none. Empty: nothing. Not asked for {@link Measure.Scope#WHOLE_COMPANY}.
     *
     * @param person null for a support session or a job of the system
     */
    Set<UUID> places(TenantId tenant, UUID person, Measure measure);

    /** False when this company, or this person, does not work with that part of the module. */
    default boolean used(TenantId tenant, UUID person, Measure measure) { return true; }

    /** A module's own list of allowed records, where empty means "no limit", as {@link #places} wants it. */
    static Set<UUID> limit(java.util.Collection<UUID> own) { return own == null || own.isEmpty() ? null : Set.copyOf(own); }
}
