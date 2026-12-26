package za.co.handyflow.platform.billing.application.internal;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.domain.model.EntitlementCalculator;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Every company's {@link EntitlementSnapshot}, from the one calculator.
 *
 * Cache: per company, for 60 seconds, in this process. Cleared by {@link EntitlementChanges} when the company, or a catalogue price, changes here.
 * A second application instance or a change made with SQL is seen within the 60 seconds. A date that passes (a trial that ends) also counts within 60 seconds.
 *
 * Failure: if the cache fails the database is read; if the full read or the calculation fails, only the account and the module rows are read again;
 * if that fails too, this throws. It never answers "allowed" because something went wrong.
 */
@Slf4j
@Service
class EntitlementService implements EntitlementSource, EntitlementChanges.Listener {

    static final Duration CACHE_FOR = Duration.ofSeconds(60);
    private static final int MAX_ENTRIES = 10_000;

    private record Cached(EntitlementSnapshot snapshot, Instant until) {}

    private final EntitlementReader reader;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, Cached> cache = new ConcurrentHashMap<>();
    /** Goes up on every change, so an answer read before a change is not stored after it. */
    private final AtomicLong changes = new AtomicLong();

    EntitlementService(EntitlementReader reader, Clock clock) {
        this.reader = reader;
        this.clock = clock;
    }

    @PostConstruct void start() { EntitlementChanges.listen(this); }

    @PreDestroy void stop() { EntitlementChanges.stopListening(this); }

    @Override
    public EntitlementSnapshot of(TenantId tenantId) {
        UUID id = tenantId.getValue();
        boolean changing = EntitlementChanges.isChanging(id);
        EntitlementSnapshot hit = changing ? null : cached(id);
        if (hit != null) return hit;
        long before = changes.get();
        EntitlementSnapshot fresh;
        try {
            fresh = EntitlementCalculator.calculate(reader.read(id), clock.instant());
        } catch (RuntimeException e) {
            log.error("Entitlement read failed for tenant={}, reading only the account and module rows: {}", id, e.getMessage());
            return EntitlementCalculator.calculate(reader.readAccessOnly(id), clock.instant());   // not cached, so the full answer is back as soon as it can be
        }
        if (!changing) store(id, fresh, before);
        return fresh;
    }

    @Override
    public void changed(UUID tenantId) {
        changes.incrementAndGet();
        if (tenantId == null) cache.clear();
        else cache.remove(tenantId);
    }

    private EntitlementSnapshot cached(UUID id) {
        try {
            Cached c = cache.get(id);
            return c != null && clock.instant().isBefore(c.until()) ? c.snapshot() : null;
        } catch (RuntimeException e) {
            log.warn("Entitlement cache failed for tenant={}: {}", id, e.getMessage());
            return null;
        }
    }

    private void store(UUID id, EntitlementSnapshot s, long before) {
        try {
            if (cache.size() >= MAX_ENTRIES) cache.clear();
            // Checked inside compute: changed() removes the same key, so it runs either before this (and is seen) or after it (and removes the entry).
            cache.compute(id, (k, old) -> changes.get() == before ? new Cached(s, clock.instant().plus(CACHE_FOR)) : null);
        } catch (RuntimeException e) {
            log.warn("Entitlement cache failed for tenant={}: {}", id, e.getMessage());
        }
    }
}
