package za.co.handyflow.platform.billing;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Where one module hands work to another (module seam step 2). Ask {@link #skip} before writing into the other module.
 *
 * Switched on one target module at a time, like entitlement enforcement:
 *  handyflow.seams.skip (comma-separated target keys, e.g. "accounting"; default empty).
 *  - Target on for the tenant: carry on, no log.
 *  - Target off and listed in handyflow.seams.skip: skip the hand-over (returns true) and log SEAM-SKIP.
 *  - Target off and not listed: carry on as before (returns false) and log SEAM-REPORT, so the counts can be
 *    checked before skipping is switched on (decision M3: report counts first).
 * Logs are throttled to the 1st and every 100th occurrence per tenant, target and seam.
 */
@Slf4j
@Component
public class Seams {

    private final Modules modules;
    private final Set<String> skipTargets;
    private final ConcurrentHashMap<String, AtomicLong> seen = new ConcurrentHashMap<>();

    public Seams(Modules modules, @Value("${handyflow.seams.skip:}") String skipCsv) {
        this.modules = modules;
        this.skipTargets = ModuleRules.parseKeys(skipCsv);
    }

    /**
     * @param target the module the caller is about to write into, e.g. "accounting"
     * @param seam   a short name for the hand-over, for the log, e.g. "pos:session-closed"
     * @return true when the caller should not hand over
     */
    public boolean skip(TenantId tenantId, String target, String seam) {
        if (tenantId == null) return false;
        if (modules.isOn(tenantId, target)) return false;
        String key = ModuleRules.normalise(target);
        boolean skipping = key != null && skipTargets.contains(key);
        long n = seen.computeIfAbsent(tenantId.getValue() + "|" + key + "|" + seam, k -> new AtomicLong()).incrementAndGet();
        if (n == 1 || n % 100 == 0) {
            log.warn("{} tenant={} target={} seam={} occurrences={}", skipping ? "SEAM-SKIP" : "SEAM-REPORT",
                    tenantId.getValue(), key, seam, n);
        }
        return skipping;
    }
}
