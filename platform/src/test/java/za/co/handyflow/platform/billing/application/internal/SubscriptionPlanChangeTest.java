package za.co.handyflow.platform.billing.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.billing.domain.model.Plan;
import za.co.handyflow.platform.billing.domain.model.Subscription;
import za.co.handyflow.platform.billing.domain.repository.PlanRepository;
import za.co.handyflow.platform.billing.domain.repository.SubscriptionRepository;
import za.co.handyflow.platform.notifications.application.BillingRecipients;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/** C3: a company cannot put itself on a plan with every module. And a new company's trial has the length of the one setting. */
class SubscriptionPlanChangeTest {

    final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    final PlanRepository plans = mock(PlanRepository.class);
    final SubscriptionService service = new SubscriptionService(subscriptions, plans, mock(EmailService.class), mock(ModuleService.class),
            mock(BillingRecipients.class), mock(JdbcTemplate.class), new TrialSettings(30),
            mock(za.co.handyflow.platform.billing.invoicing.SubscriptionEvents.class), java.time.Clock.systemUTC());
    final TenantId tenant = TenantId.of(UUID.randomUUID());

    private Plan plan(String name, int modules) throws Exception {
        Constructor<Plan> c = Plan.class.getDeclaredConstructor();
        c.setAccessible(true);
        Plan p = c.newInstance();
        ReflectionTestUtils.setField(p, "name", name);
        ReflectionTestUtils.setField(p, "displayName", name);
        ReflectionTestUtils.setField(p, "priceCents", 100);
        ReflectionTestUtils.setField(p, "maxUsers", -1);
        ReflectionTestUtils.setField(p, "includedModuleCount", modules);
        when(plans.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test @DisplayName("A plan with unlimited modules is refused with PLAN_NOT_SELF_SERVICE and nothing changes")
    void unlimitedPlanIsRefused() throws Exception {
        Plan essential = plan("ESSENTIAL", 1), enterprise = plan("ENTERPRISE", -1);
        Subscription sub = Subscription.createPilot(tenant, essential, Duration.ofDays(30));
        when(subscriptions.findByTenantId(tenant)).thenReturn(Optional.of(sub));

        assertThatThrownBy(() -> service.changePlan(tenant, enterprise.getId())).isInstanceOf(HandyFlowException.class)
                .satisfies(e -> assertThat(((HandyFlowException) e).getErrorCode()).isEqualTo("PLAN_NOT_SELF_SERVICE"));
        assertThat(sub.getPlan()).isSameAs(essential);
        verify(subscriptions, never()).save(any());
    }

    @Test @DisplayName("An ordinary plan can still be chosen")
    void ordinaryPlanIsAllowed() throws Exception {
        Plan essential = plan("ESSENTIAL", 1), professional = plan("PROFESSIONAL", 2);
        Subscription sub = Subscription.createPilot(tenant, essential, Duration.ofDays(30));
        when(subscriptions.findByTenantId(tenant)).thenReturn(Optional.of(sub));
        service.changePlan(tenant, professional.getId());
        assertThat(sub.getPlan()).isSameAs(professional);
    }

    @Test @DisplayName("A new company gets the trial length of the setting")
    void newCompanyTrialLength() throws Exception {
        Plan essential = plan("ESSENTIAL", 1);
        when(plans.findByName("ESSENTIAL")).thenReturn(Optional.of(essential));
        service.createTrialSubscription(tenant, "owner@zeta.co.za");
        Instant from = Instant.now().plus(Duration.ofDays(30));
        verify(subscriptions).save(argThat(s -> Duration.between(s.getPilotEndsAt(), from).abs().toMinutes() < 1));
    }

    @Test @DisplayName("A senseless trial length stops the server instead of giving everyone no trial or an endless one")
    void trialLengthIsChecked() {
        for (int days : new int[]{0, -1, 366}) assertThatThrownBy(() -> new TrialSettings(days)).isInstanceOf(IllegalStateException.class);
    }
}
