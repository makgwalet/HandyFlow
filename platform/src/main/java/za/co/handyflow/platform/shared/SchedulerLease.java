package za.co.handyflow.platform.shared;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Database-backed lease so a {@code @Scheduled} sweep runs on exactly one
 * application instance at a time. No extra dependency: one row per lock name
 * in {@code scheduler_locks}, claimed with an atomic upsert that only succeeds
 * when the previous lease has expired. Uses the database clock, so instance
 * clock drift is irrelevant.
 * <p>
 * {@code maxHold} is a safety valve: if an instance dies mid-sweep, another
 * instance can take over once it elapses. Set it comfortably above the
 * sweep's normal runtime.
 * <p>
 * If the project already uses ShedLock, prefer that and delete this class.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchedulerLease {

    /**
     * A job that is meant to run once at a set time keeps its lease at least this long, also when it finishes sooner. Two servers whose clocks differ by a
     * second would otherwise run a quick job one after the other.
     */
    static final Duration AT_LEAST = Duration.ofSeconds(10);
    private static final Duration LONG_JOB = Duration.ofMinutes(30);

    private final JdbcTemplate jdbc;

    /** Optional so a lease built by hand in a test still works. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.transaction.PlatformTransactionManager transactions;

    @org.springframework.beans.factory.annotation.Value("${handyflow.jobs.keep-lease:true}")
    private boolean keepLease;
    private final String instanceId = UUID.randomUUID().toString();

    /**
     * What a {@code @Scheduled} method calls. Without a lease (a class built by hand in a test) the job simply runs.
     * @param name   the name of the job: one lock, and the name under which it may look across companies ({@link TenantSession#system})
     * @param atMost if this server dies in the middle, another may start after this long; well above the normal running time
     */
    public static void run(SchedulerLease lease, String name, Duration atMost, Runnable job) {
        if (lease == null) job.run(); else lease.runExclusively(name, atMost, job);
    }

    /** As {@link #run}, with the whole job in one transaction. The transaction begins after the lease is taken and ends before it is given back. */
    public static void runInTransaction(SchedulerLease lease, String name, Duration atMost, Runnable job) {
        run(lease, name, atMost, lease == null || lease.transactions == null ? job
                : () -> new org.springframework.transaction.support.TransactionTemplate(lease.transactions).executeWithoutResult(s -> job.run()));
    }

    /** @return true if this instance acquired the lease and ran the task. The task may look across companies until it chooses one. */
    public boolean runExclusively(String lockName, Duration maxHold, Runnable task) {
        if (!tryAcquire(lockName, maxHold)) {
            log.debug("[Scheduler] '{}' is held by another instance — skipping this run", lockName); // DEBUG: a non-leader node hits this on every tick of the 30-second jobs
            return false;
        }
        try {
            TenantSession.system(lockName, task);
            return true;
        } finally {
            release(lockName, keepLease && maxHold.compareTo(LONG_JOB) >= 0 ? AT_LEAST : Duration.ZERO);
        }
    }

    private boolean tryAcquire(String lockName, Duration maxHold) {
        int rows = jdbc.update("""
                INSERT INTO scheduler_locks (lock_name, locked_until, locked_by)
                VALUES (?, now() + (?::double precision * interval '1 second'), ?)
                ON CONFLICT (lock_name) DO UPDATE
                   SET locked_until = EXCLUDED.locked_until,
                       locked_by    = EXCLUDED.locked_by
                 WHERE scheduler_locks.locked_until < now()
                """, lockName, (double) maxHold.toSeconds(), instanceId);
        return rows == 1;
    }

    private void release(String lockName, Duration atLeast) {
        try {
            jdbc.update("UPDATE scheduler_locks SET locked_until = now() + (?::double precision * interval '1 second') WHERE lock_name = ? AND locked_by = ?",
                    (double) atLeast.toSeconds(), lockName, instanceId);
        } catch (Exception e) {
            log.warn("[Scheduler] Failed to release lease '{}' (it will expire on its own): {}", lockName, e.getMessage());
        }
    }
}