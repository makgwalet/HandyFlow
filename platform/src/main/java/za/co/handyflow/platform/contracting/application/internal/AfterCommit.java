package za.co.handyflow.platform.contracting.application.internal;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs something once the surrounding transaction has committed (an email must not go out for a change that was then rolled back, and
 * must not be read before the change is visible). With no transaction in progress it runs straight away.
 * <p>
 * Code that is itself already running after the commit (the callback ContractRecordsService hands the stored executed copy to) must wrap
 * its work in {@link #nowCommitted}: Spring is still in its after-commit phase there, and a synchronisation registered at that moment is
 * never called, so the email would be lost without any error.
 */
final class AfterCommit {
    private AfterCommit() {}

    private static final ThreadLocal<Boolean> COMMITTED = ThreadLocal.withInitial(() -> false);

    static void run(Runnable task) {
        if (COMMITTED.get()) {
            task.run();
        } else if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { task.run(); }
            });
        } else {
            task.run();
        }
    }

    /** For work that already runs after the commit: everything it asks {@link #run} to do happens at once. */
    static void nowCommitted(Runnable work) {
        boolean before = COMMITTED.get();
        COMMITTED.set(true);
        try { work.run(); } finally { COMMITTED.set(before); }
    }
}
