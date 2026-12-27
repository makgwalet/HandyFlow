package za.co.handyflow.platform.identity;

import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The membership behind a field worker, for the workers module. */
public interface WorkerMemberships {

    /**
     * @param endedAt when the membership ended or will end; null when no end is known
     * @param open    counts now
     * @param version and readAt belong into the token, see MembershipVersions
     */
    record State(UUID tenantId, String firstName, String lastName, boolean worker, boolean open, Instant endedAt, Set<String> permissions, int version, long readAt) {}

    /** What an app gives, as a role of the company. */
    record AppRole(String app, String name, String moduleKey, Set<String> permissions) {}

    /** A new membership of type WORKER: no address, no password. @param endsAt null: no end */
    UUID create(TenantId tenant, String firstName, String lastName, String phone, String jobTitle, Instant endsAt);

    State of(UUID membership);

    /** Gives the role of the app. The rules for giving roles apply. @param unitIds empty: the whole company */
    void giveApp(TenantId tenant, UUID by, UUID membership, AppRole app, List<UUID> unitIds, Instant until, String reason);

    void takeApp(TenantId tenant, UUID by, UUID membership, String app, String reason);

    /** Into the history of access changes. */
    void record(TenantId tenant, UUID actor, String actorName, String action, String targetType, UUID targetId, String label, Map<String, ?> facts);
}
