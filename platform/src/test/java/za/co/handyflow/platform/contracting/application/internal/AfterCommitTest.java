package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AfterCommitTest {
    @Test
    void withoutATransactionItRunsAtOnce() {
        AtomicInteger n = new AtomicInteger();
        AfterCommit.run(n::incrementAndGet);
        assertEquals(1, n.get());
    }

    @Test
    void insideATransactionItWaitsForTheCommitAndNeverRunsOnRollback() {
        AtomicInteger n = new AtomicInteger();
        TransactionSynchronizationManager.initSynchronization();
        try {
            AfterCommit.run(n::incrementAndGet);
            assertEquals(0, n.get(), "must not run before the commit");
            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertEquals(0, n.get(), "must not run on rollback");
            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) s.afterCommit();
            assertEquals(1, n.get());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void workThatIsAlreadyAfterTheCommitRunsAtOnceEvenWhileSynchronisationIsActive() {
        AtomicInteger n = new AtomicInteger();
        TransactionSynchronizationManager.initSynchronization();
        try {
            AfterCommit.nowCommitted(() -> AfterCommit.run(n::incrementAndGet));
            assertEquals(1, n.get());
            AfterCommit.run(n::incrementAndGet);
            assertEquals(1, n.get(), "outside nowCommitted it waits for the commit again");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
