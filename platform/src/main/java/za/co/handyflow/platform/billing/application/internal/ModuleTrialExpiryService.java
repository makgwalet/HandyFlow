package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.ModuleRules;
import za.co.handyflow.platform.notifications.application.BillingRecipients;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Ends module trials that have run out and tells the company once. Each company is its own transaction, so one failure does not stop the rest,
 * and the e-mail goes out only after the change is saved. Nothing the company captured is touched.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleTrialExpiryService {

    private final JdbcTemplate jdbc;
    private final ModuleService modules;
    private final BillingRecipients recipients;
    private final EmailService email;

    public void endExpiredTrials() {
        List<UUID> tenants = jdbc.queryForList(
                "SELECT DISTINCT tenant_id FROM tenant_modules WHERE status = 'TRIAL' AND trial_ends_at <= NOW()", UUID.class);
        int ended = 0;
        for (UUID id : tenants) {
            TenantId tenant = TenantId.of(id);
            try {
                List<String> keys = modules.endExpiredTrials(tenant);
                ended += keys.size();
                tell(tenant, keys);
            } catch (Exception e) {
                log.error("Module trials could not be ended for tenant={}: {}", id, e.getMessage());
            }
        }
        if (ended > 0) log.info("Ended {} module trial(s) for {} tenant(s)", ended, tenants.size());
    }

    /** Free Core modules stay on, so ending their trial row is bookkeeping and not news. */
    private void tell(TenantId tenant, List<String> endedKeys) {
        List<String> names = endedKeys.stream().filter(k -> ModuleRules.kind(k) == ModuleRules.Kind.PAID).map(modules::moduleName).sorted().toList();
        if (names.isEmpty()) return;
        String company = jdbc.queryForList("SELECT name FROM tenants WHERE id = ?", String.class, tenant.getValue()).stream().findFirst().orElse("your business");
        String html = EmailTemplates.moduleTrialEnded(company, names, endedKeys.stream().filter(modules::notOffered).map(modules::moduleName).sorted().toList());
        String subject = names.size() == 1 ? "Your free trial of " + names.get(0) + " has ended" : "Your free trial of " + names.size() + " HandyFlow modules has ended";
        recipients.resolveBillingRecipients(tenant).forEach(r -> {
            try {
                email.send(r.email(), subject, html);
            } catch (Exception e) {
                log.error("Trial-ended e-mail failed for tenant={}: {}", tenant, e.getMessage());
            }
        });
    }
}
