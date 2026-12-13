package za.co.handyflow.platform.contracting.scheduler;

import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/** Runs a scheduled job on one server at a time, inside one transaction. Where no lease or transaction template exists (tests) it just runs. */
final class SchedulerRuns {
    private SchedulerRuns() {}

    static void run(SchedulerLease lease, TransactionTemplate tx, String lockName, Duration maxHold, Runnable job) {
        Runnable inTx = tx == null ? job : () -> tx.executeWithoutResult(s -> job.run());
        if (lease == null) inTx.run();
        else lease.runExclusively(lockName, maxHold, inTx);
    }
}
