package za.co.handyflow.platform.fuel.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a side-effect only after the caller's transaction has committed, in a transaction of its own
 * (Fuel audit E1).
 *
 * The problem: dispatching fuel called the approvals engine inside the dispatch transaction and caught any
 * exception. But the engine's own @Transactional method marks the shared transaction rollback-only when it throws,
 * so the catch did nothing: the dispatch failed with UnexpectedRollbackException after the fuel had already left the tank.
 *
 * Here the side-effect cannot affect the dispatch:
 *  - it starts only after the dispatch has committed, so a rolled-back dispatch leaves nothing behind;
 *  - it runs in a new transaction (REQUIRES_NEW), so its failure is its own;
 *  - any exception is logged and swallowed.
 * With no transaction active, it runs straight away, still in its own transaction.
 */
@Slf4j
@Component
public class FuelAfterCommit {

    private final TransactionTemplate requiresNew;

    public FuelAfterCommit(PlatformTransactionManager transactionManager) {
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** @param what a short label for the log if the task fails */
    public void run(String what, Runnable task) {
        Runnable guarded = () -> {
            try {
                requiresNew.executeWithoutResult(status -> task.run());
            } catch (RuntimeException e) {
                log.error("[Fuel] {} failed after the main action had been saved: {}", what, e.getMessage(), e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { guarded.run(); }
            });
        } else {
            guarded.run();
        }
    }
}
