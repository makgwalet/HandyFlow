package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.domain.model.PaymentFailureRules;
import za.co.handyflow.platform.billing.invoicing.BillingState.Held;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Line;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Money;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a company sees at the top of its Billing page: how it stands, what the next invoice is and when, what it owes and what is about to change. */
@Service
@RequiredArgsConstructor
public class BillingOverview {

    /** @param from first day it covers. For a company in its trial this is what it would pay if it keeps every module it is trying. */
    public record NextCharge(String from, boolean afterTrial, Money total, List<Line> lines) {}

    public record Overdue(Instant since, Instant readOnlyFrom, Instant restrictedFrom, String access) {}

    /** @param next null when the account is not charged @param balance all unpaid invoices, VAT included @param overdue null when nothing is */
    public record View(String status, String tier, boolean annual, Instant trialEndsAt, NextCharge next, String balance, Overdue overdue, List<Map<String, Object>> changes) {}

    private final JdbcTemplate jdbc;
    private final BillingStateReader reader;
    private final TierBillingFacade tiers;
    private final ChangeService changes;
    private final InvoiceEngine engine;
    private final Clock clock;

    @Transactional(readOnly = true)
    public View of(UUID tenant) {
        Map<String, Object> s = jdbc.queryForMap("SELECT status, pilot_ends_at, past_due_since FROM subscriptions WHERE tenant_id = ?", tenant);
        String status = (String) s.get("status");
        LocalDate today = engine.today();
        YearMonth month = YearMonth.from(today).plusMonths(1);
        NextCharge next = null;
        if (List.of("ACTIVE", "PAST_DUE").contains(status)) next = charge(reader.forMonth(tenant, month), month, false);
        else if ("PILOT".equals(status)) next = charge(kept(reader.today(tenant, today)), month, true);
        TierBillingFacade.Terms platform = tiers.termsOn(tenant, today, today).get(InvoiceLines.PLATFORM);
        BigDecimal balance = jdbc.queryForObject("SELECT COALESCE(SUM(total - amount_paid - amount_credited), 0) FROM billing_invoices WHERE tenant_id = ? AND status = 'SENT'", BigDecimal.class, tenant);
        Overdue overdue = null;
        if (s.get("past_due_since") != null) {
            Instant since = ((Timestamp) s.get("past_due_since")).toInstant();
            PaymentFailureRules.Stage stage = PaymentFailureRules.stage(since, clock.instant());
            overdue = new Overdue(since, stage.graceEndsAt(), stage.recoveryEndsAt(), stage.access().name());
        }
        return new View(status, platform == null ? null : platform.tierCode(), platform != null && platform.annual(), s.get("pilot_ends_at") == null ? null : ((Timestamp) s.get("pilot_ends_at")).toInstant(),
                next, InvoiceMath.cents(balance).toPlainString(), overdue, changes.waiting(tenant));
    }

    private static NextCharge charge(BillingState s, YearMonth month, boolean afterTrial) {
        List<BillingLine> lines = InvoiceLines.monthly(s, month);
        return new NextCharge(month.atDay(1).toString(), afterTrial, Money.of(InvoiceMath.totals(lines, s.vatFraction()), null), lines.stream().filter(l -> l.kind() != BillingLine.Kind.TRIAL).map(Line::of).toList());
    }

    /** The same company with every trial turned into a module it pays for. */
    static BillingState kept(BillingState s) {
        List<Held> all = s.modules().stream().map(m -> new Held(m.key(), m.name(), m.price(), false, null, m.sold(), m.locked())).toList();
        return new BillingState(s.tenantId(), all, s.terms(), s.seats(), null, s.discounts(), List.of(), List.of(), s.vatFraction());   // nothing was counted for charging during a trial
    }
}
