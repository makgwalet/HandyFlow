package za.co.handyflow.platform.payments.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payments.PaymentProvider;

import java.util.List;
import java.util.Optional;

/** The provider named in handyflow.payments.provider (NONE until one is chosen). A name without an adapter stops the start, so a typing error is seen at once. */
@Component
public class PaymentSettings {

    private final PaymentProvider provider;

    public PaymentSettings(List<PaymentProvider> all, @Value("${handyflow.payments.provider:NONE}") String name) {
        this.provider = "NONE".equalsIgnoreCase(name.strip()) ? null : all.stream().filter(p -> p.code().equalsIgnoreCase(name.strip())).findFirst()
                .orElseThrow(() -> new IllegalStateException("handyflow.payments.provider: there is no provider called " + name));
        if (provider != null && !provider.configured()) throw new IllegalStateException("handyflow.payments.provider is " + name + " but its keys are missing or wrong. See docs/payments/PAYMENTS.md");
    }

    Optional<PaymentProvider> provider() { return Optional.ofNullable(provider); }
}
