package za.co.handyflow.platform.billing.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** How long a trial lasts, for a new company and for a module it adds: one setting, handyflow.billing.trial-days (owner decision D-03, 30 days). */
@Component
public class TrialSettings {

    private final int days;

    public TrialSettings(@Value("${handyflow.billing.trial-days:30}") int days) {
        if (days < 1 || days > 365) throw new IllegalStateException("handyflow.billing.trial-days must be between 1 and 365, not " + days);
        this.days = days;
    }

    public int days() { return days; }

    public Duration length() { return Duration.ofDays(days); }
}
