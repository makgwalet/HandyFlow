package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/**
 * Fuel audit E7: one server runs each Fuel sweep.
 *
 * Seven Fuel schedulers ran on every application node, so with two nodes tenants got duplicate emails and SMS and
 * duplicate reorder requisitions. Each scheduled entry point now goes through here.
 *
 * Call this from a method that is NOT inside a transaction. The lease is taken with its own SQL; inside the
 * caller's transaction the lock row would stay invisible to other nodes until commit, and Postgres now() is the
 * transaction start time, so a second node could take the lease straight after and run the sweep again.
 * Where the sweep itself is @Transactional, call it through the Spring proxy (see FuelDeliveryNotificationScheduler).
 *
 * Without a lease bean (unit tests) the task simply runs.
 */
final class FuelSchedulerLock {

    private FuelSchedulerLock() {}

    /** @return true if this node ran the task */
    static boolean run(SchedulerLease lease, String lockName, Duration maxHold, Runnable task) {
        if (lease == null) { task.run(); return true; }
        return lease.runExclusively(lockName, maxHold, task);
    }
}
