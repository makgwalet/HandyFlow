package za.co.handyflow.platform.shared;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * What row-level security would refuse, or refuses nothing of yet: which code read or wrote which table for no company, or for another company than its own.
 * The database notes it on the connection, {@link TenantSessionDataSource} picks it up here, and every minute it is written to hf_rls_findings.
 * That table is what to fix before a module goes to ON or STRICT, and hf_rls_set_mode refuses while it has recent lines.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RlsFindings {

    record Key(String kind, String table, String caller) {}

    static final int MOST = 2_000;
    private static final String OURS = "za.co.handyflow.";
    /** The plumbing between the caller and us. */
    private static final java.util.Set<String> PLUMBING = java.util.Set.of(OURS + "platform.shared.TenantSession", OURS + "platform.shared.TenantSessionDataSource",
            OURS + "platform.shared.TenantSessionConfig", OURS + "platform.shared.TenantSessionFilter", OURS + "platform.shared.RlsFindings", OURS + "platform.shared.SchedulerLease");
    private static final StackWalker STACK = StackWalker.getInstance();
    private static final Map<Key, LongAdder> SEEN = new ConcurrentHashMap<>();

    private final JdbcTemplate jdbc;

    @Value("${handyflow.rls.session-tenant:false}")
    private boolean tells;

    /** The first of our own classes that is not plumbing or a generated proxy. */
    static String caller() {
        return STACK.walk(s -> s.filter(f -> f.getClassName().startsWith(OURS) && f.getClassName().indexOf("$$") < 0 && !PLUMBING.contains(f.getClassName()))
                .findFirst().map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName()).orElse("(framework)"));
    }

    /** @param seen what hf_rls_note wrote: words of the form KIND:table */
    static void add(String seen, String caller) {
        if (seen == null || seen.isBlank()) return;
        for (String one : seen.trim().split(" ")) {
            int colon = one.indexOf(':');
            Key k = new Key(one.substring(0, colon), one.substring(colon + 1), caller == null || caller.isBlank() ? "(unknown)" : caller);
            LongAdder n = SEEN.get(k);
            if (n == null) {
                if (SEEN.size() >= MOST) continue;
                n = SEEN.computeIfAbsent(k, x -> new LongAdder());
            }
            n.increment();
        }
    }

    @EveryServer("each server writes down what its own connections noted")
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void write() {
        SEEN.forEach((k, n) -> {
            long times = n.sumThenReset();
            if (times == 0) return;
            jdbc.update("""
                    INSERT INTO hf_rls_findings (kind, table_name, caller, seen) VALUES (?, ?, ?, ?)
                    ON CONFLICT (kind, table_name, caller) DO UPDATE SET seen = hf_rls_findings.seen + EXCLUDED.seen, last_at = now()""", k.kind(), k.table(), k.caller(), times);
        });
    }

    /** Says which database user this application is, so the database can refuse to go strict for one that is never held back. */
    @EveryServer("each server says for itself which database user it signs in with")
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 5_000)
    public void sayWhoWeAre() {
        jdbc.update("""
                INSERT INTO hf_rls_app (role_name, ignores_rls, tells) SELECT rolname, rolsuper OR rolbypassrls, ? FROM pg_roles WHERE rolname = current_user
                ON CONFLICT (role_name) DO UPDATE SET ignores_rls = EXCLUDED.ignores_rls, tells = EXCLUDED.tells, seen_at = now()""", tells);
        if (Boolean.TRUE.equals(jdbc.queryForObject(RlsStatus.ROLE, Boolean.class))) {
            log.error("The application signs in to the database with a role that ignores row-level security (superuser or BYPASSRLS). One company is kept from another by the "
                    + "queries alone. Create the application role: platform/ops/db/application-role.sql");
        }
    }

    static void reset() { SEEN.clear(); }

    static Map<Key, LongAdder> seen() { return SEEN; }
}
