package za.co.handyflow.platform.shared;

import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * What a database connection is told about who it works for, so that row-level security (V1534) can refuse other companies' rows.
 * <ul>
 *   <li>Normally that is the company of the signed-in person, from {@link TenantContext}. Nothing needs to be written for it.</li>
 *   <li>Work that starts without a sign-in and learns the company on the way (a link in an email, a customer portal, an event) says so with
 *       {@link #enter} or {@link #company}.</li>
 *   <li>A named job that must look across companies runs inside {@link #system}. As soon as it sets a company in {@link TenantContext}, or uses
 *       {@link #company}, it is held to that company again.</li>
 * </ul>
 * The connection is told when it is taken from the pool. A transaction that is already running is told again.
 */
public final class TenantSession {

    /** What to tell the connection: the company (empty if none is known) and whether this is a named cross-company job. */
    public record State(String tenantId, boolean bypass) {}

    /** {@code job} for a cross-company job, or else {@code company}. {@code before} is the company that was already chosen when the job began. */
    private record Frame(String job, String company, String before) {}

    private static final ThreadLocal<Frame> FRAME = new ThreadLocal<>();
    /** The application's data source, when connections are told their company. Null when that is switched off. */
    private static volatile DataSource told;

    private TenantSession() {}

    static void use(DataSource ds) { told = ds; }

    public static State current() {
        Frame f = FRAME.get();
        String t = context();
        if (f == null) return new State(t, false);
        if (f.company() != null) return new State(f.company(), false);
        return t.isEmpty() || t.equals(f.before()) ? new State(t, true) : new State(t, false);
    }

    private static String context() {
        String t = TenantContext.getTenantId();
        return t == null ? "" : t.trim();
    }

    /**
     * Runs a job that looks across companies. The name says which job; every name is listed in src/test/resources/security/cross-company-jobs.txt.
     * Scheduled jobs come here through {@link SchedulerLease}. Not for a request: a request has one company, or finds out which one it has.
     */
    public static <T> T system(String job, Supplier<T> work) {
        if (job == null || job.isBlank()) throw new IllegalArgumentException("A cross-company job needs a name");
        return within(new Frame(job, null, context()), work);
    }

    public static void system(String job, Runnable work) {
        system(job, () -> { work.run(); return null; });
    }

    /**
     * As {@link #system(String, Supplier)} for the rest of this request. Only for the platform's own staff, after their sign-in was checked: their console
     * works on every company. {@link TenantSessionFilter} ends it with the request.
     */
    public static void systemForThisRequest(String job) {
        FRAME.set(new Frame(job, null, context()));
    }

    /** Runs the work for one company, for code that has no signed-in person: an event, or one turn of a cross-company job. */
    public static <T> T company(UUID tenantId, Supplier<T> work) {
        return within(new Frame(null, allowed(tenantId), null), work);
    }

    public static void company(UUID tenantId, Runnable work) {
        company(tenantId, () -> { work.run(); return null; });
    }

    /**
     * The rest of this request is for this company. For a request that has no company in its sign-in and has just found it from a link or a portal
     * grant. {@link TenantSessionFilter} ends it with the request. Somebody who is signed in to one company can never enter another.
     */
    public static void enter(UUID tenantId) {
        FRAME.set(new Frame(null, allowed(tenantId), null));
        tellRunningTransaction();
    }

    /**
     * As {@link #enter(UUID)}, around the lookup that found the company: {@code return TenantSession.enter(repo.findByToken(t).orElseThrow(…), Grant::getTenantId);}
     * @param company gives a UUID or a {@link TenantId}
     */
    public static <T> T enter(T found, java.util.function.Function<? super T, ?> company) {
        Object id = company.apply(found);
        enter(id instanceof TenantId t ? t.getValue() : (UUID) id);
        return found;
    }

    /** Ends {@link #enter}. */
    static void clear() { FRAME.remove(); }

    private static String allowed(UUID tenantId) {
        String to = tenantId.toString(), now = context();
        Frame f = FRAME.get();
        if (!now.isEmpty() && !now.equals(to) && (f == null || f.job() == null)) {
            throw new IllegalStateException("Work for one company cannot continue for another");
        }
        return to;
    }

    private static <T> T within(Frame frame, Supplier<T> work) {
        Frame before = FRAME.get();
        FRAME.set(frame);
        try {
            tellRunningTransaction();
            return work.get();
        } finally {
            if (before == null) FRAME.remove(); else FRAME.set(before);
            tellRunningTransaction();
        }
    }

    /** A transaction keeps the connection it began with, so that connection must hear of the change. */
    private static void tellRunningTransaction() {
        DataSource ds = told;
        if (ds == null || !TransactionSynchronizationManager.hasResource(ds)) return;
        Connection c = DataSourceUtils.getConnection(ds);
        try {
            if (!c.isClosed()) TenantSessionDataSource.tell(c, current(), null);
        } catch (SQLException e) {
            // Also the state after a failed statement: that transaction can only be rolled back, and the next one is told afresh.
            if (!"25P02".equals(e.getSQLState())) throw new IllegalStateException("The database could not be told which company this is for", e);
        } finally {
            DataSourceUtils.releaseConnection(c, ds);
        }
    }
}
