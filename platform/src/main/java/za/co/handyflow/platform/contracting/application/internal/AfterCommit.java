package za.co.handyflow.platform.contracting.application.internal;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs something once the surrounding transaction has committed (an email must not go out for a change that was then rolled back, and
 * must not be read before the change is visible). With no transaction in progress it runs straight away.
 */
final class AfterCommit {
    private AfterCommit() {}

    static void run(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { task.run(); }
            });
        } else {
            task.run();
        }
    }
}
