package za.co.handyflow.platform.billing;

import za.co.handyflow.platform.billing.domain.model.EntitlementCalculator;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.Account;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.ModuleRow;
import za.co.handyflow.platform.billing.domain.model.SubscriptionStatus;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Companies in every state, for the entitlement tests. */
public final class EntitlementSamples {

    public static final Instant NOW = Instant.parse("2026-12-26T08:00:00Z");
    public static final UUID TENANT = UUID.randomUUID();
    public static final EntitlementSwitches ALL_ON = new EntitlementSwitches(true, true), ALL_OFF = new EntitlementSwitches(false, false);

    private EntitlementSamples() {}

    public static Instant days(long d) { return NOW.plus(Duration.ofDays(d)); }

    public static Account active() { return new Account(SubscriptionStatus.ACTIVE, null, null, days(20), null); }

    public static Account trial(long endsInDays) { return new Account(SubscriptionStatus.PILOT, days(endsInDays), null, days(endsInDays), null); }

    /** Unpaid for this long. After 7 days the nightly job has set SUSPENDED. */
    public static Account unpaid(long forDays) {
        return new Account(forDays > 7 ? SubscriptionStatus.SUSPENDED : SubscriptionStatus.PAST_DUE, null, days(-forDays), days(20), null);
    }

    public static Account cancelled(long daysAgo, long paidUntil) { return new Account(SubscriptionStatus.CANCELLED, null, null, days(paidUntil), days(-daysAgo)); }

    public static ModuleRow row(String key, String status, int price) { return new ModuleRow(key, status, null, null, false, BigDecimal.valueOf(price), null, false); }

    public static ModuleRow onTrial(String key, long endsInDays) { return new ModuleRow(key, "TRIAL", days(endsInDays), null, false, BigDecimal.valueOf(299), null, false); }

    public static ModuleRow cancelledModule(String key, long accessForDays) {
        return new ModuleRow(key, "CANCELLED", null, days(accessForDays), false, BigDecimal.valueOf(299), null, false);
    }

    public static ModuleRow legacy(String key) { return new ModuleRow(key, "LEGACY", null, null, true, BigDecimal.valueOf(299), null, false); }

    public static EntitlementFacts facts(Account account, ModuleRow... rows) {
        return new EntitlementFacts(TENANT, "ACTIVE", 3, account, List.of(rows), null, Map.of());
    }

    public static EntitlementSnapshot company(Account account, ModuleRow... rows) { return EntitlementCalculator.calculate(facts(account, rows), NOW); }

    /** A company that holds Fleet at a price, in each state. */
    public static EntitlementSnapshot inState(EntitlementState state) {
        ModuleRow fleet = row("fleet", "ACTIVE", 299);
        EntitlementSnapshot s = switch (state) {
            case TRIAL -> company(trial(10), fleet);
            case ACTIVE -> company(active(), fleet);
            case CHANGE_SCHEDULED -> company(active(), new ModuleRow("fleet", "ACTIVE", null, null, false, BigDecimal.valueOf(299), "GROWTH", true));
            case PAST_DUE -> company(unpaid(3), fleet);
            case READ_ONLY -> company(unpaid(20), fleet);
            case RESTRICTED -> company(unpaid(60), fleet);
            case CANCELLING -> company(cancelled(2, 12), fleet);
            case CLOSED -> EntitlementCalculator.calculate(new EntitlementFacts(TENANT, "CANCELLED", 3, active(), List.of(fleet), null, Map.of()), NOW);
        };
        if (s.state() != state) throw new IllegalStateException("The sample for " + state + " is " + s.state());
        return s;
    }
}
