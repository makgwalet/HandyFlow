/**
 * Taking and returning money through a payment provider, for any module (owner decision of 23 December 2026). See docs/payments/PAYMENTS.md.
 *
 * A module that is owed money implements {@link za.co.handyflow.platform.payments.PaymentOwner} and uses {@link za.co.handyflow.platform.payments.Payments}.
 * It never sees a provider, a token or a webhook. A new provider is one implementation of {@link za.co.handyflow.platform.payments.PaymentProvider}.
 */
@ApplicationModule(allowedDependencies = {"shared", "admin"})
package za.co.handyflow.platform.payments;

import org.springframework.modulith.ApplicationModule;
