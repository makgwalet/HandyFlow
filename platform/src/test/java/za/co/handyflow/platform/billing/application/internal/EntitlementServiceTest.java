package za.co.handyflow.platform.billing.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class EntitlementServiceTest {

    static final TenantId A = TenantId.of(TENANT), B = TenantId.of(UUID.randomUUID());

    static class FakeReader extends EntitlementReader {
        int reads, accessOnly;
        boolean hasFleet = true, failFull, failAll;
        Runnable duringRead = () -> { };
        FakeReader() { super(null); }
        private EntitlementFacts now() { return hasFleet ? facts(active(), row("fleet", "ACTIVE", 299)) : facts(active()); }
        @Override EntitlementFacts read(UUID id) {
            reads++;
            if (failFull || failAll) throw new IllegalStateException("database error");
            EntitlementFacts f = now();
            duringRead.run();
            return f;
        }
        @Override EntitlementFacts readAccessOnly(UUID id) {
            accessOnly++;
            if (failAll) throw new IllegalStateException("database error");
            return now();
        }
    }

    static class Ticking extends Clock {
        Instant now = NOW;
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
    }

    final FakeReader reader = new FakeReader();
    final Ticking clock = new Ticking();
    final EntitlementService service = new EntitlementService(reader, clock);

    @BeforeEach void listen() { service.start(); }

    @AfterEach void stop() {
        service.stop();
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    private boolean fleet(TenantId t) { return service.of(t).modules().containsKey("fleet"); }

    @Test @DisplayName("Answers from the cache for 60 seconds, per company")
    void cachesFor60Seconds() {
        fleet(A); fleet(A);
        assertEquals(1, reader.reads);
        fleet(B);
        assertEquals(2, reader.reads);
        clock.now = NOW.plus(Duration.ofSeconds(59)); fleet(A);
        assertEquals(2, reader.reads);
        clock.now = NOW.plus(Duration.ofSeconds(60)); fleet(A);
        assertEquals(3, reader.reads);
    }

    @Test @DisplayName("A change clears that company only; a price change clears everyone")
    void clearedOnChange() {
        fleet(A); fleet(B);
        EntitlementChanges.of(A.getValue());
        fleet(B);
        assertEquals(2, reader.reads);
        reader.hasFleet = false;
        assertFalse(fleet(A));
        EntitlementChanges.everyone();
        fleet(A); fleet(B);
        assertEquals(5, reader.reads);
    }

    @Test @DisplayName("An answer read just before a change is not stored after it")
    void changeDuringTheRead() {
        reader.duringRead = () -> { reader.duringRead = () -> { }; reader.hasFleet = false; EntitlementChanges.of(A.getValue()); };
        assertTrue(fleet(A));    // read before the change
        assertFalse(fleet(A));   // and not kept
    }

    @Test @DisplayName("Inside the transaction that changes it nothing is cached; when the transaction ends it is cleared again")
    void insideATransaction() {
        fleet(A);
        TransactionSynchronizationManager.initSynchronization();
        reader.hasFleet = false;
        EntitlementChanges.of(A.getValue());
        assertFalse(fleet(A));
        assertFalse(fleet(A));
        assertEquals(3, reader.reads);
        reader.hasFleet = true;   // rolled back
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        assertFalse(EntitlementChanges.isChanging(A.getValue()));
        assertTrue(fleet(A));
    }

    @Test @DisplayName("When the full read fails the account and modules are read again, and that answer is not kept")
    void fallsBackToTheDatabase() {
        reader.failFull = true;
        reader.hasFleet = false;
        assertFalse(fleet(A));
        assertEquals(1, reader.accessOnly);
        reader.failFull = false;
        reader.hasFleet = true;
        assertTrue(fleet(A));
    }

    @Test @DisplayName("When nothing can be read it throws; it does not say yes")
    void neverDefaultsToAllowed() {
        reader.failAll = true;
        assertThrows(IllegalStateException.class, () -> service.of(A));
    }
}
