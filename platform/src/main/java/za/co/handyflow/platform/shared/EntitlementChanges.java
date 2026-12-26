package za.co.handyflow.platform.shared;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tells the entitlement cache that a company's access changed. Every place that writes subscriptions, tenant_modules, tenant_module_subscriptions,
 * tenants.status, tenants.usage_tier or a catalogue price calls this (EntitlementWritersTest checks it). Static, like TenantContext, because JPA
 * entities and services in modules that must not depend on billing all have to reach it.
 *
 * Inside a transaction the cache is cleared at once and again when the transaction ends, and until then {@link #isChanging} is true so nothing
 * that might be rolled back, or is about to be replaced, gets cached.
 */
public final class EntitlementChanges {

    public interface Listener {
        /** @param tenantId the company, or null for every company */
        void changed(UUID tenantId);
    }

    private static final UUID EVERYONE = new UUID(0, 0);
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final ThreadLocal<Set<UUID>> CHANGING = new ThreadLocal<>();

    private EntitlementChanges() {}

    public static void listen(Listener listener) { LISTENERS.add(listener); }

    public static void stopListening(Listener listener) { LISTENERS.remove(listener); }

    /** One company changed. A null id (a company that was not found) clears everyone, because clearing too much is safe. */
    public static void of(UUID tenantId) { changed(tenantId == null ? EVERYONE : tenantId); }

    /** Something every company's access depends on changed, such as a catalogue price. */
    public static void everyone() { changed(EVERYONE); }

    /** True while this thread's transaction holds a change for the company that is not finished yet. */
    public static boolean isChanging(UUID tenantId) {
        Set<UUID> s = CHANGING.get();
        return s != null && (s.contains(EVERYONE) || s.contains(tenantId));
    }

    private static void changed(UUID id) {
        tell(id);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        Set<UUID> s = CHANGING.get();
        if (s == null) {
            Set<UUID> mine = new HashSet<>();
            CHANGING.set(mine);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void suspend() { CHANGING.remove(); }
                @Override public void resume() { CHANGING.set(mine); }
                @Override public void afterCompletion(int status) {
                    CHANGING.remove();
                    mine.forEach(EntitlementChanges::tell);
                }
            });
            s = mine;
        }
        s.add(id);
    }

    private static void tell(UUID id) {
        UUID who = EVERYONE.equals(id) ? null : id;
        for (Listener l : LISTENERS) l.changed(who);
    }
}
