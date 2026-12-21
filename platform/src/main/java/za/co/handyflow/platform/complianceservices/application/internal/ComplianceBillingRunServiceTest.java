package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceAgreement;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceAgreementRepository;
import za.co.handyflow.platform.complianceservices.dto.BillingDtos.EventView;
import za.co.handyflow.platform.complianceservices.dto.BillingDtos.Generated;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComplianceBillingRunServiceTest {

    private static final TenantId TENANT = TenantId.generate();
    private static final LocalDate TODAY = LocalDate.of(2028, 3, 1);
    private static final UUID ME = UUID.randomUUID();

    @Mock ComplianceAgreementRepository agreements;
    @Mock ComplianceAgreementService agreementService;
    @Mock ComplianceBillingService billing;
    @Mock FeatureGuard featureGuard;

    ComplianceBillingRunService service;

    @BeforeEach
    void setUp() {
        service = new ComplianceBillingRunService(agreements, agreementService, billing, featureGuard);
    }

    private static ComplianceAgreement active() {
        ComplianceAgreement a = ComplianceAgreement.draft(TENANT, UUID.randomUUID(), UUID.randomUUID(), "CA-000001", BigDecimal.ONE, BigDecimal.ONE, "ZAR",
                new ComplianceAgreement.Terms("x", LocalDate.of(2027, 3, 1), LocalDate.of(2028, 2, 29), "MONTHLY", BigDecimal.TEN, LocalDate.of(2027, 3, 1), true, 30, null, null), ME);
        a.activate(ME, "Signed by the director, emailed back");
        return a;
    }

    private static EventView view(UUID id, String blocked) {
        return new EventView(id, UUID.randomUUID(), "CA-000001", UUID.randomUUID(), "Client " + id.toString().substring(0, 4), TODAY, BigDecimal.TEN, "d", "SCHEDULED", "DUE", 0,
                null, null, null, null, null, null, List.of("raise"), blocked);
    }

    @Test
    @DisplayName("The run renews each agreement that is due, makes its bills, and carries on past one that fails")
    void run() {
        ComplianceAgreement a = active(), b = active(), c = active();
        when(agreements.findActiveForTenant(TENANT)).thenReturn(List.of(a, b, c));
        when(agreementService.renewIfDue(TENANT, a.getId(), TODAY)).thenReturn(1);
        when(agreementService.renewIfDue(TENANT, b.getId(), TODAY)).thenThrow(new IllegalStateException("boom"));
        when(agreementService.renewIfDue(TENANT, c.getId(), TODAY)).thenReturn(0);
        when(billing.generate(TENANT, a.getClientId(), a.getId(), TODAY)).thenReturn(new Generated(2, List.of()));
        when(billing.generate(TENANT, c.getClientId(), c.getId(), TODAY)).thenReturn(new Generated(1, List.of()));

        ComplianceBillingRunService.Result r = service.runForTenant(TENANT, TODAY);

        assertThat(r.agreements()).isEqualTo(3);
        assertThat(r.renewed()).isEqualTo(1);
        assertThat(r.billsMade()).isEqualTo(3);
        assertThat(r.failed()).isEqualTo(1);
        verify(billing, never()).generate(TENANT, b.getClientId(), b.getId(), TODAY);
    }

    @Test
    @DisplayName("Overnight, a tenant without the module is left alone and one failing tenant does not stop the next")
    void runAll() {
        UUID noModule = UUID.randomUUID(), broken = UUID.randomUUID(), fine = UUID.randomUUID();
        when(agreements.activeTenantIds()).thenReturn(List.of(noModule, broken, fine));
        when(featureGuard.hasModuleFor(TenantId.of(noModule), "complianceservices")).thenReturn(false);
        when(featureGuard.hasModuleFor(TenantId.of(broken), "complianceservices")).thenThrow(new IllegalStateException("db down"));
        when(featureGuard.hasModuleFor(TenantId.of(fine), "complianceservices")).thenReturn(true);
        when(agreements.findActiveForTenant(TenantId.of(fine))).thenReturn(List.of());

        service.runAll(TODAY);

        verify(agreements, never()).findActiveForTenant(TenantId.of(noModule));
        verify(agreements).findActiveForTenant(TenantId.of(fine));
    }

    @Test
    @DisplayName("Raising everything that is due raises the ones that can be raised and lists the ones that cannot, with the reason")
    void raiseDue() {
        EventView ok1 = view(UUID.randomUUID(), null), ok2 = view(UUID.randomUUID(), null), noCustomer = view(UUID.randomUUID(), "Link this client to a customer in Invoicing before raising an invoice");
        EventView fails = view(UUID.randomUUID(), null);
        when(billing.listAll(TENANT, "DUE", TODAY)).thenReturn(List.of(ok1, noCustomer, fails, ok2));
        lenient().when(billing.raise(any(), any(), any(), any(), any())).thenReturn(ok1);
        when(billing.raise(TENANT, fails.clientId(), fails.id(), ME, TODAY)).thenThrow(new IllegalStateException("Invoicing refused it"));

        ComplianceBillingRunService.RaiseResult r = service.raiseDue(TENANT, ME, TODAY);

        assertThat(r.raised()).isEqualTo(2);
        assertThat(r.failed()).isEqualTo(2);
        assertThat(r.problems()).extracting(ComplianceBillingRunService.Problem::message)
                .containsExactly("Link this client to a customer in Invoicing before raising an invoice", "Invoicing refused it");
        verify(billing, never()).raise(TENANT, noCustomer.clientId(), noCustomer.id(), ME, TODAY);
    }
}
