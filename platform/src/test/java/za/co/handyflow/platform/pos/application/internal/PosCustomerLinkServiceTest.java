package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosPayment;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;


/** Customer link through the service (phase 3, C1): a chosen customer is checked and stored; a typed name is untouched. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosCustomerLinkServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosPaymentRepository paymentRepo;
    @Mock VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @Mock za.co.handyflow.platform.crm.CrmFacade crmFacade;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final List<PosTransaction> txns = new ArrayList<>();

    @BeforeEach void memory() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(numberAllocator.next(any(), any())).thenReturn(1);
        when(transactionRepo.save(any())).thenAnswer(i -> { PosTransaction t = i.getArgument(0); if (!txns.contains(t)) txns.add(t); return t; });
    }

    private ProcessSaleRequest sale(UUID customerId, String typedName) {
        return new ProcessSaleRequest(customerId, typedName,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Item", BigDecimal.ONE, new BigDecimal("100.00"), null)),
                "CARD", null, "A1", null, null, null, null);
    }

    private static za.co.handyflow.platform.crm.CustomerSummary summary(UUID id, String name, boolean blocked) {
        return new za.co.handyflow.platform.crm.CustomerSummary(id, name, "a@b.co.za", "0820000000", null, null, null,
                blocked ? za.co.handyflow.platform.crm.domain.model.CustomerStatus.BLOCKED : za.co.handyflow.platform.crm.domain.model.CustomerStatus.ACTIVE);
    }

    @Test void aChosenCustomerIsStoredWithTheirCrmNameWhenNoNameWasTyped() {
        UUID id = UUID.randomUUID();
        when(crmFacade.findCustomerById(tenant, id)).thenReturn(Optional.of(summary(id, "Smith Hardware", false)));

        TransactionResponse r = service.processSale(tenant, user, "Ann", sale(id, null));

        assertThat(r.customerId()).isEqualTo(id);
        assertThat(r.customerName()).isEqualTo("Smith Hardware");
    }

    @Test void aTypedNameIsKeptWhenOneWasGiven() {
        UUID id = UUID.randomUUID();
        when(crmFacade.findCustomerById(tenant, id)).thenReturn(Optional.of(summary(id, "Smith Hardware", false)));
        assertThat(service.processSale(tenant, user, "Ann", sale(id, "Mr Smith")).customerName()).isEqualTo("Mr Smith");
    }

    @Test void anUnknownCustomerIsRefusedAndNothingIsWritten() {
        UUID id = UUID.randomUUID();
        when(crmFacade.findCustomerById(tenant, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann", sale(id, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("customer was not found");
        assertThat(txns).isEmpty();
    }

    @Test void aBlockedCustomerStillBuys_theScreenOnlyWarns() {
        UUID id = UUID.randomUUID();
        when(crmFacade.findCustomerById(tenant, id)).thenReturn(Optional.of(summary(id, "Blocked Co", true)));
        assertThat(service.processSale(tenant, user, "Ann", sale(id, null)).customerId()).isEqualTo(id);
    }

    @Test void aTypedNameWithNoCustomerIdNeverTouchesCrm() {
        TransactionResponse r = service.processSale(tenant, user, "Ann", sale(null, "Walk-in Bob"));
        assertThat(r.customerId()).isNull();
        assertThat(r.customerName()).isEqualTo("Walk-in Bob");
        org.mockito.Mockito.verifyNoInteractions(crmFacade);
    }

    @Test void searchPassesTheTextOnAndMarksBlockedCustomers() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        when(crmFacade.searchActiveCustomers(tenant, "Smi", 10)).thenReturn(List.of(summary(a, "Smith", false), summary(b, "Smithers", true)));
        var out = service.searchCustomers(tenant, "Smi");
        assertThat(out).extracting(CustomerPick::name, CustomerPick::blocked).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Smith", false), org.assertj.core.groups.Tuple.tuple("Smithers", true));
    }
}
