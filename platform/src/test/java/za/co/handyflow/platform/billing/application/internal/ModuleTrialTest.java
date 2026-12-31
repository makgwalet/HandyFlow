package za.co.handyflow.platform.billing.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.admin.DiscountFacade;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.domain.model.ModuleCatalogue;
import za.co.handyflow.platform.billing.domain.model.TenantModule;
import za.co.handyflow.platform.billing.domain.repository.ModuleCatalogueRepository;
import za.co.handyflow.platform.billing.domain.repository.TenantModuleRepository;
import za.co.handyflow.platform.notifications.application.BillingRecipients;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** H2 and H3: how long a module trial lasts, when it stops counting, and what happens when it is over. */
class ModuleTrialTest {

    final ModuleCatalogueRepository catalogue = mock(ModuleCatalogueRepository.class);
    final TenantModuleRepository modules = mock(TenantModuleRepository.class);
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final DiscountFacade discounts = mock(DiscountFacade.class);
    final TierBillingFacade tiers = mock(TierBillingFacade.class);
    final ModuleService service = new ModuleService(catalogue, modules, jdbc, discounts, new TrialSettings(30), tiers, java.time.Clock.systemUTC(), mock(ModuleImpact.class));
    final UUID id = UUID.randomUUID();
    final TenantId tenant = TenantId.of(id);

    @BeforeEach void fleetExists() {
        when(tiers.paidUntil(any(), any(), any())).thenReturn(java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1));
        ModuleCatalogue fleet = mock(ModuleCatalogue.class);
        when(fleet.getName()).thenReturn("Fleet");
        when(fleet.isSold()).thenReturn(true);
        when(fleet.isOnSale()).thenReturn(true);
        when(fleet.getMonthlyPrice()).thenReturn(new BigDecimal("299"));
        when(catalogue.findByKey("fleet")).thenReturn(Optional.of(fleet));
        when(discounts.resolveAndRecordDiscount(any(), any(), any(), any(), any())).thenReturn(new DiscountFacade.DiscountOutcome(null, null));
    }

    private void companyTrialEnds(Instant at) {
        when(jdbc.queryForObject(contains("pilot_ends_at"), eq(Timestamp.class), any(Object[].class))).thenReturn(at == null ? null : Timestamp.from(at));
    }

    private void has(TenantModule m) { when(modules.findByTenantAndKey(id, "fleet")).thenReturn(Optional.ofNullable(m)); }

    private TenantModule saved() {
        var c = org.mockito.ArgumentCaptor.forClass(TenantModule.class);
        verify(modules).save(c.capture());
        return c.getValue();
    }

    private static Instant in(int days) { return Instant.now().plus(Duration.ofDays(days)); }
    private static boolean about(Instant a, Instant b) { return Duration.between(a, b).abs().toMinutes() < 1; }

    @Test @DisplayName("Activating a batch gives the standard 30 days")
    void batchUsesTheSetting() {
        companyTrialEnds(null); has(null);
        service.activateModules(tenant, List.of("fleet"), null);
        assertThat(about(saved().getTrialEndsAt(), in(30))).isTrue();
    }

    @Test @DisplayName("A module trial never runs past the company's own trial, to the minute")
    void cappedAtTheCompanyTrial() {
        Instant end = in(2); companyTrialEnds(end); has(null);
        service.activateModule(tenant, "fleet", null, null);
        assertThat(about(saved().getTrialEndsAt(), end)).isTrue();
    }

    @Test @DisplayName("TRIAL counts only before its end date, and not without one")
    void trialAccess() {
        assertThat(TenantModule.createTrial(id, "fleet", in(1)).isAccessible()).isTrue();
        assertThat(TenantModule.createTrial(id, "fleet", in(-1)).isAccessible()).isFalse();
        assertThat(TenantModule.createTrial(id, "fleet", null).isAccessible()).isFalse();
    }

    @Test @DisplayName("Cancelling a trial keeps only what is left of it, and cancelling twice adds nothing")
    void cancellingATrialBuysNoTime() {
        Instant end = in(1);
        TenantModule m = TenantModule.createTrial(id, "fleet", end);
        m.cancel(in(20));
        assertThat(m.getAccessUntil()).isEqualTo(end);
        m.cancel(in(20));
        assertThat(m.getAccessUntil()).isEqualTo(end);
        TenantModule over = TenantModule.createTrial(id, "fleet", in(-3));
        over.cancel(in(20));
        assertThat(over.isAccessible()).isFalse();
    }

    @Test @DisplayName("Adding a module whose trial has run out subscribes to it, and the preview says so first")
    void afterTheTrialItIsPaid() {
        companyTrialEnds(null); has(TenantModule.createTrial(id, "fleet", in(-1)));
        assertThat(service.getActivationPreview(tenant, "fleet").trialEndsAt()).isNull();
        service.activateModule(tenant, "fleet", null, null);
        assertThat(saved().getStatus()).isEqualTo("ACTIVE");
        verify(tiers).moduleStarted(eq(id), eq("fleet"), any());   // its days are charged on the next invoice
    }

    @Test @DisplayName("A trial is not charged for")
    void aTrialStartsNoCharge() {
        companyTrialEnds(null); has(null);
        service.activateModule(tenant, "fleet", null, null);
        verify(tiers, never()).moduleStarted(any(), any(), any());
    }

    @Test @DisplayName("A paid module stays on until the end of what is paid for, and its price ends then")
    void cancellingAPaidModule() {
        TenantModule m = TenantModule.createActive(id, "fleet");
        has(m);
        when(tiers.paidUntil(any(), any(), any())).thenReturn(java.time.LocalDate.of(2030, 3, 1));
        service.cancelModule(tenant, "fleet");
        assertThat(m.getAccessUntil()).isEqualTo(Instant.parse("2030-02-28T21:59:59Z"));
        verify(tiers).end(eq(id), eq("fleet"), eq(java.time.LocalDate.of(2030, 3, 1)), any());
    }

    @Test @DisplayName("A running trial is left as it is")
    void runningTrialIsUntouched() {
        has(TenantModule.createTrial(id, "fleet", in(5)));
        service.activateModule(tenant, "fleet", null, null);
        verify(modules, never()).save(any());
    }

    @Test @DisplayName("A company that only had the module through its old plan still gets its trial, and cancelling ends the old access")
    void legacyModule() {
        TenantModule old = TenantModule.createActive(id, "fleet");
        org.springframework.test.util.ReflectionTestUtils.setField(old, "status", "LEGACY");
        org.springframework.test.util.ReflectionTestUtils.setField(old, "legacyAccess", true);
        companyTrialEnds(null); has(old);
        assertThat(service.getActivationPreview(tenant, "fleet").trialEndsAt()).isNotNull();
        service.activateModule(tenant, "fleet", null, null);
        assertThat(saved().getStatus()).isEqualTo("TRIAL");
        assertThat(old.isLegacyAccess()).isTrue();
        service.cancelModule(tenant, "fleet");
        assertThat(old.isLegacyAccess()).isFalse();
    }

    @Test @DisplayName("Cancelling closes module_subscriptions too")
    void cancelClosesBothRecords() {
        has(TenantModule.createActive(id, "fleet"));
        service.cancelModule(tenant, "fleet");
        verify(jdbc).update(ModuleService.CLOSE_MODULE_SUBSCRIPTION_SQL, id, "fleet");
    }

    @Test @DisplayName("The nightly job tells each company once, names paid modules only, and carries on after a failure")
    void theJobTellsTheCompany() {
        UUID broken = UUID.randomUUID();
        ModuleService ending = mock(ModuleService.class);
        BillingRecipients recipients = mock(BillingRecipients.class);
        EmailService email = mock(EmailService.class);
        when(jdbc.queryForList(contains("DISTINCT tenant_id"), eq(UUID.class))).thenReturn(List.of(broken, id));
        when(ending.endExpiredTrials(TenantId.of(broken))).thenThrow(new IllegalStateException("boom"));
        when(ending.endExpiredTrials(tenant)).thenReturn(List.of("fleet", "invoicing"));
        when(ending.moduleName("fleet")).thenReturn("Fleet");
        when(jdbc.queryForList(contains("SELECT name FROM tenants"), eq(String.class), any(Object[].class))).thenReturn(List.of("Zeta"));
        Recipient owner = Recipient.external("Owner", "owner@zeta.co.za", null);
        when(recipients.resolveBillingRecipients(tenant)).thenReturn(List.of(owner));

        new ModuleTrialExpiryService(jdbc, ending, recipients, email).endExpiredTrials();

        verify(email, times(1)).send(eq("owner@zeta.co.za"), eq("Your free trial of Fleet has ended"), argThat((String h) -> h.contains("Zeta") && !h.contains("nvoicing") && !h.contains("cannot be added")));
    }

    @Test @DisplayName("A module that is not offered cannot be started, and whoever has it keeps it")
    void notOfferedMeansNotAdded() {
        ModuleCatalogue hidden = mock(ModuleCatalogue.class);
        when(hidden.isSold()).thenReturn(true);
        when(hidden.menuName()).thenReturn("Accountant");
        when(catalogue.findByKey("fleet")).thenReturn(Optional.of(hidden));
        companyTrialEnds(null); has(null);
        assertThatThrownBy(() -> service.activateModule(tenant, "fleet", null, null)).hasMessage("Accountant cannot be added at the moment");
        verify(modules, never()).save(any());
        has(TenantModule.createTrial(id, "fleet", in(9)));
        assertThat(service.activateModule(tenant, "fleet", null, null).status()).isEqualTo("TRIAL");
        assertThat(za.co.handyflow.platform.shared.EmailTemplates.moduleTrialEnded("Zeta", List.of("Accountant"), List.of("Accountant"))).contains("Accountant cannot be added in Billing");
    }

    @Test @DisplayName("The job runs under a lease")
    void theJobIsLeased() throws Exception {
        String s = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/za/co/handyflow/platform/billing/application/internal/ModuleTrialExpiryScheduler.java"));
        assertThat(s).contains("lease.runExclusively(\"billing-module-trial-expiry\"");
    }
}
